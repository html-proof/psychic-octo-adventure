import uuid
from datetime import datetime, timezone
from typing import Any

from sqlalchemy import func, select
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.song import Song


class MusicRepository:
    def __init__(self, session: AsyncSession) -> None:
        self.session = session

    async def get_song_by_id(self, song_id: uuid.UUID) -> Song | None:
        result = await self.session.execute(select(Song).where(Song.id == song_id))
        return result.scalar_one_or_none()

    async def get_song_by_provider_id(self, provider: str, provider_song_id: str) -> Song | None:
        result = await self.session.execute(
            select(Song).where(
                Song.provider == provider,
                Song.provider_song_id == provider_song_id,
            )
        )
        return result.scalar_one_or_none()

    async def upsert_song(
        self,
        *,
        provider: str,
        provider_song_id: str,
        title: str,
        artist_name: str | None = None,
        album_name: str | None = None,
        album_id: str | None = None,
        language: str | None = None,
        genre: str | None = None,
        duration: int | None = None,
        artwork_url: str | None = None,
        metadata: dict[str, Any] | None = None,
    ) -> Song:
        """
        Concurrency-safe upsert using unique constraint (provider, provider_song_id).
        Prevents duplicate song metadata across users.
        """
        now = datetime.now(timezone.utc)
        meta = metadata or {}

        insert_stmt = pg_insert(Song).values(
            id=uuid.uuid4(),
            provider=provider,
            provider_song_id=provider_song_id,
            title=title or provider_song_id,
            artist_name=artist_name,
            album_name=album_name,
            album_id=album_id,
            language=language,
            genre=genre,
            duration=duration,
            artwork_url=artwork_url,
            metadata=meta,
            created_at=now,
            updated_at=now,
        )

        update_values: dict[str, Any] = {
            "title": func.coalesce(func.nullif(insert_stmt.excluded.title, ""), Song.title),
            "artist_name": func.coalesce(insert_stmt.excluded.artist_name, Song.artist_name),
            "album_name": func.coalesce(insert_stmt.excluded.album_name, Song.album_name),
            "album_id": func.coalesce(insert_stmt.excluded.album_id, Song.album_id),
            "language": func.coalesce(insert_stmt.excluded.language, Song.language),
            "genre": func.coalesce(insert_stmt.excluded.genre, Song.genre),
            "duration": func.coalesce(insert_stmt.excluded.duration, Song.duration),
            "artwork_url": func.coalesce(insert_stmt.excluded.artwork_url, Song.artwork_url),
            "updated_at": now,
        }
        if meta:
            update_values["metadata"] = Song.song_metadata.op("||")(insert_stmt.excluded["metadata"])

        stmt = insert_stmt.on_conflict_do_update(
            constraint="uq_songs_provider_song_id",
            set_=update_values,
        ).returning(Song)
        result = await self.session.execute(stmt, execution_options={"populate_existing": True})
        return result.scalar_one()

    async def list_songs_by_ids(self, song_ids: list[uuid.UUID]) -> list[Song]:
        if not song_ids:
            return []
        result = await self.session.execute(select(Song).where(Song.id.in_(song_ids)))
        return list(result.scalars().all())

    async def list_catalog_songs(
        self,
        *,
        languages: list[str] | None = None,
        limit: int = 100,
    ) -> list[Song]:
        stmt = select(Song).order_by(Song.updated_at.desc()).limit(limit)
        if languages:
            lowered = [lang.lower() for lang in languages if lang]
            if lowered:
                stmt = (
                    select(Song)
                    .where(func.lower(Song.language).in_(lowered))
                    .order_by(Song.updated_at.desc())
                    .limit(limit)
                )
        result = await self.session.execute(stmt)
        return list(result.scalars().all())
