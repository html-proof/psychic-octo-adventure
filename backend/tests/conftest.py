import os
import sys
import uuid
from collections.abc import AsyncGenerator
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

import pytest
import pytest_asyncio
from alembic import command
from alembic.config import Config
from httpx import ASGITransport, AsyncClient
from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine

# Ensure backend and repo root are importable
BACKEND_DIR = Path(__file__).resolve().parents[1]
REPO_ROOT = BACKEND_DIR.parent
for p in (str(BACKEND_DIR), str(REPO_ROOT)):
    if p not in sys.path:
        sys.path.insert(0, p)

TEST_DATABASE_URL = os.environ.get(
    "TEST_DATABASE_URL",
    "postgresql+asyncpg://postgres@127.0.0.1:55432/music_app_test",
)
TEST_PROJECT_ID = "demo-music-app-test"

os.environ["DATABASE_URL"] = TEST_DATABASE_URL
os.environ["FIREBASE_PROJECT_ID"] = TEST_PROJECT_ID
os.environ["APP_ENV"] = "test"

from app.core.cache import CacheBackend  # noqa: E402
from app.core.config import Settings  # noqa: E402
from app.core.database import get_db_session  # noqa: E402
from app.core.exceptions import AuthenticationError, NotFoundError, UpstreamProviderError, UpstreamTimeoutError  # noqa: E402
from app.core.firebase import FirebaseIdentity, FirebaseTokenVerifier  # noqa: E402
from app.integrations.gaanapy_client import GaanaPyClient  # noqa: E402
from app.main import create_app  # noqa: E402
from app.schemas.music import (  # noqa: E402
    ArtworkUrls,
    NormalizedAlbum,
    NormalizedArtist,
    NormalizedPlaylist,
    NormalizedSong,
    StreamUrls,
)


class MockFirebaseTokenVerifier(FirebaseTokenVerifier):
    """
    Isolated test double simulating Firebase Admin SDK token verification.
    Supports valid, expired, revoked, invalid, wrong-project, and disabled cases.
    """

    def __init__(self, settings: Settings) -> None:
        super().__init__(settings)
        self._initialized = True
        self._init_error = None
        self.tokens: dict[str, FirebaseIdentity | Exception] = {}
        self.revoked_uids: list[str] = []
        self.deleted_uids: list[str] = []

    @property
    def is_initialized(self) -> bool:
        return self._initialized

    def initialize(self) -> bool:
        return self._initialized

    def register_token(
        self,
        token: str,
        *,
        uid: str,
        email: str | None = None,
        email_verified: bool = True,
        display_name: str | None = "Test User",
        profile_image: str | None = "https://example.com/avatar.png",
        provider_id: str = "google.com",
        project_id: str = TEST_PROJECT_ID,
        issued_at: datetime | None = None,
        expires_at: datetime | None = None,
    ) -> FirebaseIdentity:
        now = datetime.now(timezone.utc)
        identity = FirebaseIdentity(
            firebase_uid=uid,
            email=email if email_verified else None,
            email_verified=email_verified,
            display_name=display_name,
            profile_image=profile_image,
            provider_id=provider_id,
            project_id=project_id,
            issued_at=issued_at or now,
            expires_at=expires_at or (now + timedelta(hours=1)),
            raw_claims={"uid": uid, "aud": project_id, "iss": f"https://securetoken.google.com/{project_id}"},
        )
        self.tokens[token] = identity
        return identity

    def register_error(self, token: str, error: Exception) -> None:
        self.tokens[token] = error

    def verify_id_token(self, id_token: str, check_revoked: bool | None = None) -> FirebaseIdentity:
        if not id_token or not id_token.strip():
            raise AuthenticationError("Missing Firebase ID token.", error_code="token_missing")
        if id_token not in self.tokens:
            raise AuthenticationError("Invalid Firebase ID token.", error_code="token_invalid")
        entry = self.tokens[id_token]
        if isinstance(entry, Exception):
            raise entry
        if entry.project_id != self._settings.firebase_project_id:
            raise AuthenticationError(
                "Firebase ID token belongs to a different project.",
                error_code="token_wrong_project",
            )
        if entry.expires_at and entry.expires_at < datetime.now(timezone.utc):
            raise AuthenticationError("Firebase ID token has expired.", error_code="token_expired")
        if check_revoked and entry.firebase_uid in self.revoked_uids:
            raise AuthenticationError("Firebase ID token has been revoked.", error_code="token_revoked")
        return entry

    def revoke_refresh_tokens(self, firebase_uid: str) -> bool:
        self.revoked_uids.append(firebase_uid)
        return True

    def delete_user(self, firebase_uid: str) -> bool:
        self.deleted_uids.append(firebase_uid)
        return True


class FakeGaanaPyClient(GaanaPyClient):
    """Deterministic test double for GaanaPy provider calls."""

    def __init__(self, cache: CacheBackend | None = None) -> None:
        super().__init__(provider="gaana", timeout_seconds=5.0, cache=cache, gaanapy_instance=None)
        self.should_fail = False
        self.should_timeout = False
        self.songs_db: list[NormalizedSong] = [
            NormalizedSong(
                provider="gaana",
                provider_song_id="kesariya-brahmastra",
                track_id="101",
                title="Kesariya",
                artist_name="Arijit Singh, Pritam",
                artist_ids="2, 19",
                artist_seokeys="arijit-singh, pritam",
                album_name="Brahmastra",
                album_id="5001",
                album_seokey="brahmastra",
                language="Hindi",
                genre="Romantic, Bollywood",
                duration_seconds=268,
                artwork_url="https://cdn.example/kesariya_l.jpg",
                artwork=ArtworkUrls(large="https://cdn.example/kesariya_l.jpg"),
                stream_urls=StreamUrls(high_quality="https://cdn.example/kesariya_128.m3u8"),
                song_url="https://gaana.com/song/kesariya-brahmastra",
                metadata={"popularity": 95},
            ),
            NormalizedSong(
                provider="gaana",
                provider_song_id="tum-hi-ho",
                track_id="102",
                title="Tum Hi Ho",
                artist_name="Arijit Singh",
                artist_ids="2",
                artist_seokeys="arijit-singh",
                album_name="Aashiqui 2",
                album_id="5002",
                album_seokey="aashiqui-2",
                language="Hindi",
                genre="Romantic",
                duration_seconds=262,
                artwork_url="https://cdn.example/tumhiho_l.jpg",
                metadata={"popularity": 98},
            ),
            NormalizedSong(
                provider="gaana",
                provider_song_id="tyler-herro",
                track_id="103",
                title="Tyler Herro",
                artist_name="Jack Harlow",
                artist_ids="817522",
                artist_seokeys="jack-harlow",
                album_name="Tyler Herro",
                album_id="3487503",
                album_seokey="tyler-herro",
                language="English",
                genre="Hip Hop",
                duration_seconds=156,
                artwork_url="https://cdn.example/tyler_l.jpg",
                metadata={"popularity": 90},
            ),
        ]

    def _guard(self) -> None:
        if self.should_timeout:
            raise UpstreamTimeoutError()
        if self.should_fail:
            raise UpstreamProviderError()

    async def search_songs(self, query: str, limit: int = 20) -> list[NormalizedSong]:
        self._guard()
        q = query.lower()
        return [
            s for s in self.songs_db
            if q in s.title.lower() or (s.artist_name and q in s.artist_name.lower()) or q in s.provider_song_id
        ][:limit]

    async def search_albums(self, query: str, limit: int = 20) -> list[NormalizedAlbum]:
        self._guard()
        return [
            NormalizedAlbum(
                provider="gaana",
                provider_album_id="brahmastra",
                album_id="5001",
                title="Brahmastra",
                artist_name="Pritam",
                language="Hindi",
                track_count=5,
            )
        ][:limit]

    async def search_artists(self, query: str, limit: int = 20) -> list[NormalizedArtist]:
        self._guard()
        return [
            NormalizedArtist(
                provider="gaana",
                provider_artist_id="arijit-singh",
                artist_id="2",
                name="Arijit Singh",
            )
        ][:limit]

    async def get_song(self, seokey: str) -> NormalizedSong:
        self._guard()
        for s in self.songs_db:
            if s.provider_song_id == seokey:
                return s
        raise NotFoundError("Song not found.")

    async def get_album(self, seokey: str) -> NormalizedAlbum:
        self._guard()
        if seokey != "brahmastra":
            raise NotFoundError("Album not found.")
        return NormalizedAlbum(
            provider="gaana",
            provider_album_id="brahmastra",
            album_id="5001",
            title="Brahmastra",
            artist_name="Pritam",
            language="Hindi",
            track_count=1,
            tracks=[self.songs_db[0]],
        )

    async def get_artist(self, seokey: str, limit: int = 20, page: int = 1) -> NormalizedArtist:
        self._guard()
        if seokey != "arijit-singh":
            raise NotFoundError("Artist not found.")
        return NormalizedArtist(
            provider="gaana",
            provider_artist_id="arijit-singh",
            artist_id="2",
            name="Arijit Singh",
            top_tracks=self.songs_db[:2],
            total_tracks=2,
        )

    async def get_playlist(self, seokey: str) -> NormalizedPlaylist:
        self._guard()
        if seokey != "hindi-top-50":
            raise NotFoundError("Playlist not found.")
        return NormalizedPlaylist(
            provider="gaana",
            provider_playlist_id="hindi-top-50",
            title="Hindi Top 50",
            track_count=2,
            tracks=self.songs_db[:2],
        )

    async def get_trending(self, language: str, limit: int = 20) -> list[NormalizedSong]:
        self._guard()
        matched = [s for s in self.songs_db if (s.language or "").lower() == language.lower()]
        return matched[:limit]

    async def get_new_releases(self, language: str, limit: int = 20) -> tuple[list[NormalizedSong], list[NormalizedAlbum]]:
        self._guard()
        tracks = await self.get_trending(language, limit)
        albums = [
            NormalizedAlbum(
                provider="gaana",
                provider_album_id="brahmastra",
                album_id="5001",
                title="Brahmastra",
                artist_name="Pritam",
                language=language,
                track_count=5,
            )
        ]
        return tracks, albums


@pytest.fixture(scope="session", autouse=True)
def apply_migrations() -> None:
    alembic_ini = str(BACKEND_DIR / "alembic.ini")
    cfg = Config(alembic_ini)
    cfg.set_main_option("script_location", str(BACKEND_DIR / "migrations"))
    cfg.set_main_option("sqlalchemy.url", TEST_DATABASE_URL)
    command.downgrade(cfg, "base")
    command.upgrade(cfg, "head")


@pytest.fixture(scope="session")
def test_settings() -> Settings:
    return Settings(
        database_url=TEST_DATABASE_URL,
        firebase_project_id=TEST_PROJECT_ID,
        app_env="test",
        redis_url=None,
        enforce_logout_token_cutoff=True,
        playback_continue_listening_min_seconds=5.0,
        playback_continue_listening_max_percent=95.0,
    )


@pytest_asyncio.fixture
async def db_engine(test_settings: Settings):
    engine = create_async_engine(test_settings.async_database_url, future=True)
    yield engine
    await engine.dispose()


@pytest_asyncio.fixture
async def db_session_factory(db_engine):
    return async_sessionmaker(bind=db_engine, class_=AsyncSession, expire_on_commit=False, autoflush=False)


@pytest_asyncio.fixture(autouse=True)
async def clean_tables(db_engine) -> AsyncGenerator[None, None]:
    yield
    async with db_engine.begin() as conn:
        await conn.execute(
            text(
                "TRUNCATE TABLE recommendation_interactions, user_playlist_songs, user_playlists, "
                "saved_playlists, saved_artists, saved_albums, user_library, playback_events, "
                "listening_history, search_history, user_preferences, songs, users CASCADE"
            )
        )


@pytest_asyncio.fixture
async def db_session(db_session_factory) -> AsyncGenerator[AsyncSession, None]:
    async with db_session_factory() as session:
        yield session


@pytest.fixture
def mock_firebase(test_settings: Settings) -> MockFirebaseTokenVerifier:
    return MockFirebaseTokenVerifier(test_settings)


@pytest.fixture
def fake_gaanapy() -> FakeGaanaPyClient:
    return FakeGaanaPyClient(cache=CacheBackend(redis_url=None))


@pytest_asyncio.fixture
async def client(
    test_settings: Settings,
    db_session_factory,
    mock_firebase: MockFirebaseTokenVerifier,
    fake_gaanapy: FakeGaanaPyClient,
) -> AsyncGenerator[AsyncClient, None]:
    app = create_app(
        settings=test_settings,
        firebase_verifier=mock_firebase,
        gaanapy_client=fake_gaanapy,
        init_external_services=False,
    )

    async def override_get_db() -> AsyncGenerator[AsyncSession, None]:
        async with db_session_factory() as session:
            try:
                yield session
            except Exception:
                await session.rollback()
                raise

    app.dependency_overrides[get_db_session] = override_get_db

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://testserver") as ac:
        yield ac
