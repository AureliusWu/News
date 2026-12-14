package com.aureliuswu.news

import java.io.File
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test

internal val reference = Instant.parse("2026-12-13T23:52:00Z")
private const val source = """{"name":"测试通讯社","slug":"example","publisher":"Publisher"}"""
private const val first = """{
    "id":1458875721083701, "title":"世界 AI 报道", "summary":null, "image_url":null,
    "published_at":"2026-12-13T23:47:33Z", "url":"https://example.org/news/1?q=a%20b",
    "source":$source, "category":"technology", "region":"china", "language":"zh"
}"""
private const val second = """{
    "id":28, "title":"A second story", "summary":"A plain text extract.", "image_url":null,
    "published_at":"2026-12-13T20:47:33Z", "url":"https://example.org/news/2",
    "source":$source, "category":"science", "region":"europe", "language":"en"
}"""

internal fun fixture(
    generated: Instant = reference,
    articles: String = "$first,$second",
    count: Int = 2,
): String = """
    {
        "schema_version":1, "generated_at":"$generated", "content_sha256":"${"f".repeat(64)}",
        "articles":[$articles], "sources":[$source],
        "health":{"configured":38, "healthy":34, "gate_pass":true},
        "meta":{"publication_mode":"snapshot", "article_count":$count},
        "snapshot_id":"165663b6287b18dec0be13c5", "unconsumed":{"extra":"accepted"}
    }
""".trimIndent()

class SnapshotTest {
    private fun decode(payload: String, now: Instant = reference) =
        SnapshotCodec.decode(payload.toByteArray(), now)

    private fun reject(payload: String, expected: Problem = Problem.INVALID) {
        assertEquals(expected, assertThrows(Rejected::class.java) { decode(payload) }.problem)
    }

    @Test fun preservesSourceAndPublicationTimeWithoutInventingSummary() {
        val result = decode(fixture(reference.minusNanos(123_456_000)))
        assertEquals(reference.minusNanos(123_456_000), result.generatedAt)
        assertEquals(34, result.healthy)
        assertEquals(38, result.configured)
        assertEquals(2, result.articles.size)
        with(result.articles.first()) {
            assertEquals(1458875721083701L, id)
            assertEquals("测试通讯社", publisher)
            assertEquals("世界 AI 报道", title)
            assertEquals(null, summary)
            assertEquals(Instant.parse("2026-12-13T23:47:33Z"), publishedAt)
        }
    }

    @Test fun respectsTwoAndSeventyTwoHourBoundaries() {
        val edition = decode(fixture())
        assertFalse(edition.isDelayed(reference.plus(Duration.ofHours(2))))
        assertTrue(edition.isDelayed(reference.plusSeconds(7201)))
        assertTrue(edition.isUsable(reference.plus(Duration.ofHours(72))))
        assertFalse(edition.isUsable(reference.plusSeconds(72 * 3600 + 1)))
        reject(fixture(reference.minusSeconds(72 * 3600 + 1)), Problem.EXPIRED)
        reject(fixture(reference.plusSeconds(301)))
        reject(fixture().replace("2026-12-13T23:47:33Z", "2026-12-14T01:52:00Z"))
    }

    @Test fun rejectsMalformedPartialAndUnpublishedPayloads() {
        reject("{")
        reject(fixture().replace(""""schema_version":1""", """"schema_version":2"""))
        reject(fixture().replace(""""gate_pass":true""", """"gate_pass":false"""))
        reject(fixture().replace(""""publication_mode":"snapshot"""", """"publication_mode":"preview""""))
        reject(fixture(count = 4))
        reject(fixture(articles = "", count = 0), Problem.EMPTY)
        reject(fixture().replace("f".repeat(64), "unknown"))
        reject(fixture().replace("世界 AI 报道", " "))
        reject(fixture().replace("世界 AI 报道", "A".repeat(501)))
        reject(fixture().replace("A plain text extract.", "A".repeat(281)))
        reject(fixture().replaceFirst("example\"", "unknown\""))
        reject(fixture().replace("2026-12-13T23:47:33Z", "unknown"))
    }

    @Test fun rejectsDuplicateOrUnsafeRowsRatherThanCachingAPartialEdition() {
        reject(fixture(articles = "$first,$first"))
        reject(fixture().replace(""""id":28""", """"id":1458875721083701"""))
        reject(fixture().replace("https://example.org/news/2", "https://example.org/news/1?q=a%20b"))
        reject(fixture().replace("https://example.org/news/2", "javascript:alert(1)"))
        reject(fixture().replace(""""image_url":null""", """"image_url":"file:///tmp/x""""))
        reject(fixture().replace("1458875721083701", "9007199254740992"))
    }

    @Test fun onlyOrdinaryHttpLinksWithoutCredentialsCanLeaveTheApp() {
        listOf(
            "file:///etc/passwd", "javascript:alert(1)", "content://foo/bar", "intent://open",
            "https://example.org@evil.invalid", "http://user:pass@news.invalid/feed",
            "https:///missing", "//example.com/path", "https://evil.invalid\\@example.org",
            "https://example.com\n/path", "https://example.org:99999/path",
        ).forEach { assertFalse(it, safeOriginalUrl(it)) }
        assertTrue(safeOriginalUrl("https://example.org/世界?a=a%20b#reference"))
        assertTrue(safeOriginalUrl("http://news.example.org/story"))
    }

    @Test fun filtersAreCombinedWithoutChangingOriginalOrder() {
        val rows = decode(fixture()).articles
        assertEquals(rows, Filters().applyTo(rows))
        assertEquals(rows.take(1), Filters(query = "  ai  ", language = "zh").applyTo(rows))
        assertEquals(rows.takeLast(1), Filters(region = "europe", category = "science").applyTo(rows))
        assertEquals(rows, Filters(query = "通讯社").applyTo(rows))
        assertTrue(Filters(language = "en", category = "technology").applyTo(rows).isEmpty())
        assertEquals("unlisted", languageName("unlisted"))
    }

    @Test fun boundedInputChecksActualStreamBytes() {
        val data = "test".toByteArray()
        assertTrue(data.contentEquals(data.inputStream().readLimited(4)))
        assertThrows(Rejected::class.java) { data.inputStream().readLimited(3) }
        assertThrows(Rejected::class.java) {
            SnapshotCodec.decode(ByteArray(MAX_SNAPSHOT_BYTES + 1), reference)
        }
        assertThrows(Rejected::class.java) {
            SnapshotCodec.decode(byteArrayOf(0x80.toByte()), reference)
        }
    }

    @Test fun optionallyValidateASavedProductionSnapshot() {
        val path = System.getProperty("news.snapshot")
        assumeNotNull(path)
        val bytes = File(requireNotNull(path)).inputStream().use { it.readLimited() }
        val edition = SnapshotCodec.decode(bytes, Instant.now())
        assertTrue(edition.articles.isNotEmpty())
        val chinese = Filters(language = "zh").applyTo(edition.articles).size
        println("Published snapshot: ${edition.generatedAt}; articles=${edition.articles.size}; " +
            "zh=$chinese; sources=${edition.healthy}/${edition.configured}")
    }
}
