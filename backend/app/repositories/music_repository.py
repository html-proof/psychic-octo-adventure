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

    @staticmethod
    def _build_upsert_stmt(rows: list[dict[str, Any]], now: datetime, *, include_metadata: bool) -> Any:
        insert_stmt = pg_insert(Song).values(rows)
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
        if include_metadata:
            update_values["metadata"] = Song.song_metadata.op("||")(insert_stmt.excluded["metadata"])
        return insert_stmt.on_conflict_do_update(
            constraint="uq_songs_provider_song_id",
            set_=update_values,
        ).returning(Song)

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
        stmt = self._build_upsert_stmt(
            [
                {
                    "id": uuid.uuid4(),
                    "provider": provider,
                    "provider_song_id": provider_song_id,
                    "title": title or provider_song_id,
                    "artist_name": artist_name,
                    "album_name": album_name,
                    "album_id": album_id,
                    "language": language,
                    "genre": genre,
                    "duration": duration,
                    "artwork_url": artwork_url,
                    "metadata": meta,
                    "created_at": now,
                    "updated_at": now,
                }
            ],
            now,
            include_metadata=bool(meta),
        )
        result = await self.session.execute(stmt, execution_options={"populate_existing": True})
        return result.scalar_one()

    async def upsert_songs_batch(self, items: list[dict[str, Any]]) -> dict[tuple[str, str], Song]:
        """Single-round-trip deterministic sorted batch upsert for songs."""
        if not items:
            return {}
        now = datetime.now(timezone.utc)
        deduped: dict[tuple[str, str], dict[str, Any]] = {}
        any_meta = False
        for item in items:
            provider = str(item["provider"])
            pid = str(item["provider_song_id"])
            key = (provider, pid)
            if key in deduped:
                continue
            meta = item.get("metadata") or {}
            if meta:
                any_meta = True
            deduped[key] = {
                "id": uuid.uuid4(),
                "provider": provider,
                "provider_song_id": pid,
                "title": item.get("title") or pid,
                "artist_name": item.get("artist_name"),
                "album_name": item.get("album_name"),
                "album_id": item.get("album_id"),
                "language": item.get("language"),
                "genre": item.get("genre"),
                "duration": item.get("duration"),
                "artwork_url": item.get("artwork_url"),
                "metadata": meta,
                "created_at": now,
                "updated_at": now,
            }

        ordered_rows = [deduped[k] for k in sorted(deduped.keys())]
        stmt = self._build_upsert_stmt(ordered_rows, now, include_metadata=any_meta)
        result = await self.session.execute(stmt, execution_options={"populate_existing": True})
        rows = list(result.scalars().all())
        return {(row.provider, row.provider_song_id): row for row in rows}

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
