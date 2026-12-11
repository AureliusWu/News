"""Exercise the Compose worker and the Nginx-proxied API without real feeds."""

import json
import os
import subprocess
import sys
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Thread
from urllib.parse import urlsplit
from urllib.request import urlopen

SOURCE = {
    "id": "compose-smoke",
    "name": "Compose Smoke",
    "publisher": "Compose Smoke",
    "homepage": "https://example.test",
    "feed_url": "https://example.test/feed",
    "country": "GB",
    "region": "world",
    "language": "en",
    "category": "world",
}
FEED = {"id": 1, "feed_url": SOURCE["feed_url"], "parsing_error_count": 0}
ARTICLE = {
    "id": 1,
    "title": "Compose smoke headline",
    "url": "https://example.test/news/1",
    "published_at": datetime.now(timezone.utc).isoformat(),
    "content": "<p>Compose smoke summary.</p>",
}


class MinifluxFixture(BaseHTTPRequestHandler):
    def send_json(self, value):
        data = json.dumps(value).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        routes = {
            "/healthcheck": {},
            "/v1/feeds": [FEED],
            "/v1/categories": [{"id": 1, "title": "Global News / world"}],
            "/v1/feeds/1": FEED,
            "/v1/feeds/1/entries": {"entries": [ARTICLE], "total": 1},
        }
        path = urlsplit(self.path).path
        if path in routes:
            self.send_json(routes[path])
        else:
            self.send_error(404)

    def do_PUT(self):
        if self.path != "/v1/feeds/1":
            self.send_error(404)
            return
        self.rfile.read(int(self.headers["Content-Length"]))
        self.send_json(FEED)


def run_worker():
    with TemporaryDirectory() as directory:
        registry = Path(directory) / "sources.json"
        registry.write_text(json.dumps({"version": 1, "sources": [SOURCE]}), encoding="utf-8")
        with ThreadingHTTPServer(("127.0.0.1", 0), MinifluxFixture) as server:
            thread = Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                subprocess.run(
                    [sys.executable, "-m", "worker.sync_feeds", "--once"],
                    env={
                        **os.environ,
                        "MINIFLUX_URL": f"http://127.0.0.1:{server.server_port}",
                        "SOURCE_REGISTRY_PATH": str(registry),
                        "NEWS_INITIAL_FULL_REFRESH": "false",
                    },
                    check=True,
                    timeout=60,
                )
            finally:
                server.shutdown()
                thread.join()


def read_api(path):
    with urlopen(f"http://frontend/api/v1/{path}", timeout=10) as response:
        assert response.headers.get_content_type() == "application/json", path
        return json.load(response)


def main():
    with urlopen("http://frontend/", timeout=10) as response:
        assert response.headers.get_content_type() == "text/html"
        assert 'id="app"' in response.read().decode()
    health = read_api("health")
    assert health["status"] == "healthy" and health["database_connected"] is True, health

    run_worker()

    page = read_api("news?source=compose-smoke")
    assert len(page["items"]) == 1, page
    item = page["items"][0]
    assert item["title"] == ARTICLE["title"] and item["url"] == ARTICLE["url"], item
    assert item["summary"] == "Compose smoke summary.", item
    assert item["source"]["slug"] == SOURCE["id"], item
    meta = read_api("meta")
    assert meta["article_count"] == 1 and meta["last_sync_at"], meta
    print("Compose integration passed: worker fixture, Postgres, and Nginx-proxied API.")


if __name__ == "__main__":
    main()
