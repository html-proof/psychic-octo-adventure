import asyncio
import json
import logging
import time
from typing import Any

from redis.asyncio import Redis
from redis.exceptions import RedisError

logger = logging.getLogger(__name__)


class CacheBackend:
    """Optional Redis cache with graceful in-memory TTL fallback."""

    def __init__(self, redis_url: str | None = None, default_ttl: int = 300) -> None:
        self._redis_url = redis_url
        self._default_ttl = default_ttl
        self._redis: Redis | None = None
        self._memory: dict[str, tuple[float, str]] = {}
        self._lock = asyncio.Lock()
        self._redis_available = False

    async def connect(self) -> None:
        if not self._redis_url:
            logger.info("REDIS_URL not configured; using in-memory TTL cache.")
            return
        try:
            client = Redis.from_url(
                self._redis_url,
                encoding="utf-8",
                decode_responses=True,
                socket_connect_timeout=2,
                socket_timeout=2,
            )
            await client.ping()
            self._redis = client
            self._redis_available = True
            logger.info("Connected to Redis cache.")
        except (RedisError, OSError) as exc:
            logger.warning("Redis unavailable (%s); falling back to in-memory TTL cache.", type(exc).__name__)
            self._redis = None
            self._redis_available = False

    async def close(self) -> None:
        if self._redis is not None:
            try:
                await self._redis.aclose()
            except Exception:
                pass
        self._redis = None
        self._redis_available = False
        self._memory.clear()

    @property
    def backend_name(self) -> str:
        return "redis" if self._redis_available and self._redis is not None else "memory"

    async def ping(self) -> bool:
        if self._redis is not None and self._redis_available:
            try:
                await self._redis.ping()
                return True
            except (RedisError, OSError):
                return False
        return False

    async def get_json(self, key: str) -> Any | None:
        if self._redis is not None and self._redis_available:
            try:
                raw = await self._redis.get(key)
                return json.loads(raw) if raw is not None else None
            except (RedisError, OSError, ValueError):
                logger.warning("Redis GET failed; falling back to memory cache.")
                self._redis_available = False

        async with self._lock:
            entry = self._memory.get(key)
            if entry is None:
                return None
            expires_at, raw = entry
            if expires_at <= time.monotonic():
                self._memory.pop(key, None)
                return None
            return json.loads(raw)

    async def set_json(self, key: str, value: Any, ttl_seconds: int | None = None) -> None:
        ttl = ttl_seconds if ttl_seconds is not None else self._default_ttl
        serialized = json.dumps(value, default=str)
        if self._redis is not None and self._redis_available:
            try:
                await self._redis.set(key, serialized, ex=ttl)
                return
            except (RedisError, OSError):
                logger.warning("Redis SET failed; falling back to memory cache.")
                self._redis_available = False

        async with self._lock:
            # Simple bound to keep in-memory cache from growing unboundedly.
            if len(self._memory) > 1000:
                now = time.monotonic()
                expired = [k for k, (exp, _) in self._memory.items() if exp <= now]
                for k in expired:
                    self._memory.pop(k, None)
                if len(self._memory) > 1000:
                    oldest_key = min(self._memory, key=lambda k: self._memory[k][0])
                    self._memory.pop(oldest_key, None)
            self._memory[key] = (time.monotonic() + ttl, serialized)

    async def delete(self, key: str) -> None:
        if self._redis is not None and self._redis_available:
            try:
                await self._redis.delete(key)
            except (RedisError, OSError):
                pass
        async with self._lock:
            self._memory.pop(key, None)
