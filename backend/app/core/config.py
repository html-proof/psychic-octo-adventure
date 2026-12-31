from functools import lru_cache
from typing import List

from pydantic import Field, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Application settings loaded from environment variables / .env file."""

    model_config = SettingsConfigDict(
        env_file=(".env", "backend/.env"),
        env_file_encoding="utf-8",
        case_sensitive=False,
        extra="ignore",
    )

    # Application
    app_name: str = "GaanaPy Music Backend"
    app_env: str = "development"
    log_level: str = "INFO"
    debug: bool = False
    api_v1_prefix: str = "/api/v1"

    # Database
    database_url: str = Field(
        default="postgresql+asyncpg://music_app:change_me@localhost:5432/music_app"
    )
    db_pool_size: int = 10
    db_max_overflow: int = 20
    db_echo: bool = False
    db_ssl_require: bool | None = None
    db_statement_cache_size: int | None = None

    # Optional Supabase metadata (NOT used for auth — Firebase Auth is the only auth system)
    supabase_url: str | None = None

    # Redis (optional)
    redis_url: str | None = None
    cache_default_ttl_seconds: int = 300

    # Firebase Admin SDK
    firebase_project_id: str | None = None
    firebase_credentials_path: str | None = None
    firebase_credentials_json: str | None = None
    firebase_check_revoked: bool = False
    enforce_logout_token_cutoff: bool = True

    # CORS
    cors_origins: str = "http://localhost:3000,http://127.0.0.1:3000"

    # GaanaPy upstream provider & region
    gaanapy_timeout_seconds: float = 20.0
    gaanapy_default_provider: str = "gaana"
    default_region: str = "IN"
    default_language: str = "Hindi"
    indian_catalog_languages: str = (
        "Hindi,Punjabi,Tamil,Telugu,Malayalam,Kannada,Bengali,"
        "Marathi,Gujarati,Haryanvi,Bhojpuri,Rajasthani,Urdu,Odia,Assamese,"
        "Santali,Konkani,Kashmiri,Sindhi,Manipuri,Maithili,Dogri,Sanskrit"
    )

    # Playback validation safeguards
    playback_max_clock_skew_seconds: float = 5.0
    playback_max_tick_seconds: float = 300.0
    playback_completion_threshold_percent: float = 90.0
    playback_continue_listening_min_seconds: float = 5.0
    playback_continue_listening_max_percent: float = 95.0

    # Rate / pagination limits
    default_page_size: int = 20
    max_page_size: int = 100

    @field_validator(
        "firebase_credentials_path",
        "firebase_credentials_json",
        "redis_url",
        "firebase_project_id",
        "supabase_url",
        mode="before",
    )
    @classmethod
    def _empty_str_to_none(cls, value):
        if isinstance(value, str) and not value.strip():
            return None
        return value

    @property
    def indian_language_set(self) -> set[str]:
        return {
            lang.strip().lower()
            for lang in self.indian_catalog_languages.split(",")
            if lang.strip()
        }

    @property
    def cors_origin_list(self) -> List[str]:
        origins = [o.strip() for o in self.cors_origins.split(",") if o.strip()]
        return origins or ["http://localhost:3000"]

    @property
    def is_production(self) -> bool:
        return self.app_env.lower() == "production"

    @property
    def async_database_url(self) -> str:
        """Ensure asyncpg scheme is used if a standard postgresql:// URL is supplied."""
        url = self.database_url
        if url.startswith("postgresql://"):
            return url.replace("postgresql://", "postgresql+asyncpg://", 1)
        if url.startswith("postgres://"):
            return url.replace("postgres://", "postgresql+asyncpg://", 1)
        return url


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    return Settings()
