from collections.abc import AsyncGenerator
from typing import Any
from urllib.parse import urlparse

from sqlalchemy import MetaData, text
from sqlalchemy.ext.asyncio import (
    AsyncEngine,
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)
from sqlalchemy.orm import DeclarativeBase

from app.core.config import Settings, get_settings

NAMING_CONVENTION = {
    "ix": "ix_%(column_0_label)s",
    "uq": "uq_%(table_name)s_%(column_0_name)s",
    "ck": "ck_%(table_name)s_%(constraint_name)s",
    "fk": "fk_%(table_name)s_%(column_0_name)s_%(referred_table_name)s",
    "pk": "pk_%(table_name)s",
}


class Base(DeclarativeBase):
    metadata = MetaData(naming_convention=NAMING_CONVENTION)


_engine: AsyncEngine | None = None
_session_factory: async_sessionmaker[AsyncSession] | None = None


def build_asyncpg_connect_args(settings: Settings) -> dict[str, Any]:
    """
    Build asyncpg connect_args safely for local PostgreSQL and hosted Supabase PostgreSQL.
    - Auto-enables SSL for *.supabase.co / *.pooler.supabase.com
    - Disables prepared statement cache when using Supabase Transaction Pooler (:6543)
    """
    parsed = urlparse(settings.async_database_url)
    host = (parsed.hostname or "").lower()
    port = parsed.port
    is_supabase = host.endswith(".supabase.co") or host.endswith(".pooler.supabase.com")

    args: dict[str, Any] = {}
    ssl_required = settings.db_ssl_require if settings.db_ssl_require is not None else is_supabase
    if ssl_required and "ssl=" not in (parsed.query or ""):
        args["ssl"] = "require"

    if settings.db_statement_cache_size is not None:
        args["statement_cache_size"] = settings.db_statement_cache_size
    elif is_supabase and port == 6543:
        args["statement_cache_size"] = 0

    return args


def init_db(settings: Settings | None = None) -> tuple[AsyncEngine, async_sessionmaker[AsyncSession]]:
    global _engine, _session_factory
    cfg = settings or get_settings()
    connect_args = build_asyncpg_connect_args(cfg)
    _engine = create_async_engine(
        cfg.async_database_url,
        echo=cfg.db_echo,
        pool_pre_ping=True,
        pool_size=cfg.db_pool_size,
        max_overflow=cfg.db_max_overflow,
        connect_args=connect_args,
        future=True,
    )
    _session_factory = async_sessionmaker(
        bind=_engine,
        class_=AsyncSession,
        expire_on_commit=False,
        autoflush=False,
    )
    return _engine, _session_factory


def get_engine() -> AsyncEngine:
    if _engine is None:
        init_db()
    assert _engine is not None
    return _engine


def get_session_factory() -> async_sessionmaker[AsyncSession]:
    if _session_factory is None:
        init_db()
    assert _session_factory is not None
    return _session_factory


async def dispose_db() -> None:
    global _engine, _session_factory
    if _engine is not None:
        await _engine.dispose()
    _engine = None
    _session_factory = None


async def get_db_session() -> AsyncGenerator[AsyncSession, None]:
    session_factory = get_session_factory()
    async with session_factory() as session:
        try:
            yield session
        except Exception:
            await session.rollback()
            raise


async def check_db_health() -> bool:
    try:
        engine = get_engine()
        async with engine.connect() as conn:
            await conn.execute(text("SELECT 1"))
        return True
    except Exception:
        return False
