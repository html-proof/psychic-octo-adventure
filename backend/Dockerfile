FROM python:3.12-slim AS runtime

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PYTHONPATH=/workspace:/workspace/backend

WORKDIR /workspace

# Install minimal runtime/build libs for asyncpg/cryptography if wheels aren't present
RUN apt-get update && apt-get install -y --no-install-recommends \
    curl \
    && rm -rf /var/lib/apt/lists/*

# Create non-root user
RUN addgroup --system appgroup && adduser --system --ingroup appgroup appuser

COPY backend/requirements.txt /workspace/backend/requirements.txt
RUN pip install --no-cache-dir --upgrade pip \
    && pip install --no-cache-dir -r /workspace/backend/requirements.txt

# Copy existing GaanaPy library (reused as music-provider layer)
COPY api /workspace/api
COPY app.py /workspace/app.py

# Copy application backend
COPY backend /workspace/backend
RUN sed -i 's/\r$//' /workspace/backend/entrypoint.sh \
    && chmod +x /workspace/backend/entrypoint.sh \
    && chown -R appuser:appgroup /workspace

USER appuser
WORKDIR /workspace/backend

EXPOSE 8001

HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
    CMD curl -fsS "http://127.0.0.1:${PORT:-8001}/health" || exit 1

ENTRYPOINT ["/workspace/backend/entrypoint.sh"]
