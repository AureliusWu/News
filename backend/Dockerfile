FROM python:3.12-slim
WORKDIR /app
COPY backend/requirements.lock .
RUN python -m pip install --no-cache-dir -r requirements.lock
COPY backend/app ./app
COPY backend/alembic.ini backend/pytest.ini ./
COPY backend/migrations ./migrations
COPY backend/tests ./tests
COPY worker ./worker
COPY config ./config
COPY backend/config/event_promotions.json backend/config/event_quality_gate.json ./config/
# Debian reserves the news account.
RUN useradd --create-home --uid 10001 news-app
USER news-app
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]