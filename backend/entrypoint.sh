#!/bin/sh
set -e

echo "Running Alembic database migrations..."
alembic upgrade head

PORT="${PORT:-8001}"
echo "Starting FastAPI backend on port ${PORT}..."
if [ "$#" -eq 0 ]; then
    exec uvicorn app.main:app --host 0.0.0.0 --port "${PORT}"
else
    exec "$@"
fi
