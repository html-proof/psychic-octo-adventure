import logging
import time
import uuid
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request, Response
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse

from app.api.v1.router import api_v1_router
from app.core.cache import CacheBackend
from app.core.config import Settings, get_settings
from app.core.database import check_db_health, dispose_db, init_db
from app.core.exceptions import register_exception_handlers
from app.core.firebase import FirebaseTokenVerifier, set_firebase_verifier
from app.core.logging import configure_logging
from app.integrations.gaanapy_client import GaanaPyClient

logger = logging.getLogger(__name__)


def create_app(
    settings: Settings | None = None,
    *,
    firebase_verifier: FirebaseTokenVerifier | None = None,
    gaanapy_client: GaanaPyClient | None = None,
    init_external_services: bool = True,
) -> FastAPI:
    cfg = settings or get_settings()
    configure_logging(log_level=cfg.log_level, json_format=cfg.is_production)

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        if init_external_services:
            init_db(cfg)
            cache = CacheBackend(redis_url=cfg.redis_url, default_ttl=cfg.cache_default_ttl_seconds)
            await cache.connect()
            app.state.cache = cache

            verifier = firebase_verifier or FirebaseTokenVerifier(cfg)
            if firebase_verifier is None:
                verifier.initialize()
            set_firebase_verifier(verifier)
            app.state.firebase_verifier = verifier

            provider = gaanapy_client or GaanaPyClient(
                provider=cfg.gaanapy_default_provider,
                timeout_seconds=cfg.gaanapy_timeout_seconds,
                cache=cache,
                region=cfg.default_region,
                default_language=cfg.default_language,
                regional_languages=cfg.indian_language_set,
            )
            await provider.start()
            app.state.gaanapy_client = provider
        else:
            if firebase_verifier is not None:
                set_firebase_verifier(firebase_verifier)
                app.state.firebase_verifier = firebase_verifier
            if gaanapy_client is not None:
                app.state.gaanapy_client = gaanapy_client

        logger.info("%s started (env=%s)", cfg.app_name, cfg.app_env)
        try:
            yield
        finally:
            if init_external_services:
                if hasattr(app.state, "gaanapy_client") and app.state.gaanapy_client:
                    await app.state.gaanapy_client.close()
                if hasattr(app.state, "cache") and app.state.cache:
                    await app.state.cache.close()
                await dispose_db()
            logger.info("%s stopped.", cfg.app_name)

    app = FastAPI(
        title=cfg.app_name,
        version="1.0.0",
        description=(
            "Production-grade modular monolith backend for music streaming powered by "
            "Firebase Authentication (Google Sign-In), PostgreSQL (SQLAlchemy 2.0 + Alembic), "
            "and GaanaPy."
        ),
        lifespan=lifespan,
    )

    if firebase_verifier is not None:
        set_firebase_verifier(firebase_verifier)
        app.state.firebase_verifier = firebase_verifier
    if gaanapy_client is not None:
        app.state.gaanapy_client = gaanapy_client

    app.add_middleware(
        CORSMiddleware,
        allow_origins=cfg.cors_origin_list,
        allow_credentials=True,
        allow_methods=["GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"],
        allow_headers=["Authorization", "Content-Type", "X-Request-ID", "X-Region", "Accept-Language"],
        expose_headers=["X-Request-ID"],
    )

    @app.middleware("http")
    async def request_context_and_security_headers(request: Request, call_next) -> Response:
        request_id = request.headers.get("X-Request-ID") or str(uuid.uuid4())
        request.state.request_id = request_id
        start = time.perf_counter()
        response = await call_next(request)
        duration_ms = round((time.perf_counter() - start) * 1000, 2)
        response.headers["X-Request-ID"] = request_id
        response.headers["X-Content-Type-Options"] = "nosniff"
        response.headers["X-Frame-Options"] = "DENY"
        response.headers["Referrer-Policy"] = "strict-origin-when-cross-origin"
        response.headers["Cache-Control"] = "no-store" if request.url.path.startswith("/api/v1/auth") else response.headers.get("Cache-Control", "no-cache")
        logger.info("%s %s -> %s (%.2fms) rid=%s", request.method, request.url.path, response.status_code, duration_ms, request_id)
        return response

    register_exception_handlers(app)
    app.include_router(api_v1_router, prefix=cfg.api_v1_prefix)

    @app.get("/health", tags=["Health"])
    async def health() -> dict:
        return {"status": "ok", "service": cfg.app_name, "env": cfg.app_env}

    @app.get("/ready", tags=["Health"])
    async def readiness() -> JSONResponse:
        db_ok = await check_db_health()
        verifier: FirebaseTokenVerifier | None = getattr(app.state, "firebase_verifier", None)
        cache: CacheBackend | None = getattr(app.state, "cache", None)
        status_code = 200 if db_ok else 503
        return JSONResponse(
            status_code=status_code,
            content={
                "status": "ready" if db_ok else "degraded",
                "database": "connected" if db_ok else "unreachable",
                "firebase_auth": verifier.status if verifier else "not_initialized",
                "cache": cache.backend_name if cache else "disabled",
            },
        )

    @app.get("/", tags=["Health"])
    async def root() -> dict:
        return {
            "service": cfg.app_name,
            "docs": "/docs",
            "openapi": "/openapi.json",
            "api_v1": cfg.api_v1_prefix,
        }

    return app


app = create_app()
