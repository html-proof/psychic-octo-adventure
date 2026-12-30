import uuid
from datetime import datetime, timezone
from typing import Any

from sqlalchemy import delete, func, select
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.models.library import (
    SavedAlbum,
    SavedArtist,
    SavedPlaylist,
    UserLibrary,
    UserPlaylist,
    UserPlaylistSong,
)


class LibraryRepository:
    def __init__(self, session: AsyncSession) -> None:
        self.session = session

    async def upsert_song(
        self, user_id: uuid.UUID, song_id: uuid.UUID, is_favorite: bool = True
    ) -> UserLibrary:
        now = datetime.now(timezone.utc)
        stmt = (
            pg_insert(UserLibrary)
            .values(
                id=uuid.uuid4(),
                user_id=user_id,
                song_id=song_id,
                is_favorite=is_favorite,
                added_at=now,
            )
            .on_conflict_do_update(
                constraint="uq_user_library_user_song",
                set_={"is_favorite": is_favorite, "added_at": now},
            )
            .returning(UserLibrary.id)
        )
        entry_id = (await self.session.execute(stmt)).scalar_one()
        result = await self.session.execute(
            select(UserLibrary).options(selectinload(UserLibrary.song)).where(UserLibrary.id == entry_id)
        )
        return result.scalar_one()

    async def remove_song(self, user_id: uuid.UUID, song_id: uuid.UUID) -> bool:
        res = await self.session.execute(
            delete(UserLibrary).where(UserLibrary.user_id == user_id, UserLibrary.song_id == song_id)
        )
        return (res.rowcount or 0) > 0

    async def list_songs(
        self, user_id: uuid.UUID, *, favorites_only: bool = False, page: int = 1, page_size: int = 20
    ) -> tuple[list[UserLibrary], int]:
        filters = [UserLibrary.user_id == user_id]
        if favorites_only:
            filters.append(UserLibrary.is_favorite.is_(True))
        total = (await self.session.execute(select(func.count(UserLibrary.id)).where(*filters))).scalar_one()
        stmt = (
            select(UserLibrary)
            .options(selectinload(UserLibrary.song))
            .where(*filters)
            .order_by(UserLibrary.added_at.desc())
            .offset((page - 1) * page_size)
            .limit(page_size)
        )
        return list((await self.session.execute(stmt)).scalars().all()), int(total)

    async def upsert_album(
        self,
        *,
        user_id: uuid.UUID,
        provider: str,
        provider_album_id: str,
        title: str,
        artist_name: str | None,
        artwork_url: str | None,
        metadata: dict[str, Any],
    ) -> SavedAlbum:
        now = datetime.now(timezone.utc)
        stmt = (
            pg_insert(SavedAlbum)
            .values(
                id=uuid.uuid4(),
                user_id=user_id,
                provider=provider,
                provider_album_id=provider_album_id,
                title=title,
                artist_name=artist_name,
                artwork_url=artwork_url,
                metadata=metadata or {},
                added_at=now,
            )
            .on_conflict_do_update(
                constraint="uq_saved_albums_user_provider_id",
                set_={
                    "title": title,
                    "artist_name": artist_name,
                    "artwork_url": artwork_url,
                    "metadata": metadata or {},
                    "added_at": now,
                },
            )
            .returning(SavedAlbum)
        )
        return (await self.session.execute(stmt, execution_options={"populate_existing": True})).scalar_one()

    async def list_albums(self, user_id: uuid.UUID, page: int, page_size: int) -> tuple[list[SavedAlbum], int]:
        total = (
            await self.session.execute(select(func.count(SavedAlbum.id)).where(SavedAlbum.user_id == user_id))
        ).scalar_one()
        stmt = (
            select(SavedAlbum)
            .where(SavedAlbum.user_id == user_id)
            .order_by(SavedAlbum.added_at.desc())
            .offset((page - 1) * page_size)
            .limit(page_size)
        )
        return list((await self.session.execute(stmt)).scalars().all()), int(total)

    async def remove_album(self, user_id: uuid.UUID, album_row_id: uuid.UUID) -> bool:
        res = await self.session.execute(
            delete(SavedAlbum).where(SavedAlbum.user_id == user_id, SavedAlbum.id == album_row_id)
        )
        return (res.rowcount or 0) > 0

    async def upsert_artist(
        self,
        *,
        user_id: uuid.UUID,
        provider: str,
        provider_artist_id: str,
        name: str,
        artwork_url: str | None,
        metadata: dict[str, Any],
    ) -> SavedArtist:
        now = datetime.now(timezone.utc)
        stmt = (
            pg_insert(SavedArtist)
            .values(
                id=uuid.uuid4(),
                user_id=user_id,
                provider=provider,
                provider_artist_id=provider_artist_id,
                name=name,
                artwork_url=artwork_url,
                metadata=metadata or {},
                added_at=now,
            )
            .on_conflict_do_update(
                constraint="uq_saved_artists_user_provider_id",
                set_={
                    "name": name,
                    "artwork_url": artwork_url,
                    "metadata": metadata or {},
                    "added_at": now,
                },
            )
            .returning(SavedArtist)
        )
        return (await self.session.execute(stmt, execution_options={"populate_existing": True})).scalar_one()

    async def list_artists(self, user_id: uuid.UUID, page: int, page_size: int) -> tuple[list[SavedArtist], int]:
        total = (
            await self.session.execute(select(func.count(SavedArtist.id)).where(SavedArtist.user_id == user_id))
        ).scalar_one()
        stmt = (
            select(SavedArtist)
            .where(SavedArtist.user_id == user_id)
            .order_by(SavedArtist.added_at.desc())
            .offset((page - 1) * page_size)
            .limit(page_size)
        )
        return list((await self.session.execute(stmt)).scalars().all()), int(total)

    async def remove_artist(self, user_id: uuid.UUID, artist_row_id: uuid.UUID) -> bool:
        res = await self.session.execute(
            delete(SavedArtist).where(SavedArtist.user_id == user_id, SavedArtist.id == artist_row_id)
        )
        return (res.rowcount or 0) > 0

    async def upsert_saved_playlist(
        self,
        *,
        user_id: uuid.UUID,
        provider: str,
        provider_playlist_id: str,
        title: str,
        artwork_url: str | None,
        metadata: dict[str, Any],
    ) -> SavedPlaylist:
        now = datetime.now(timezone.utc)
        stmt = (
            pg_insert(SavedPlaylist)
            .values(
                id=uuid.uuid4(),
                user_id=user_id,
                provider=provider,
                provider_playlist_id=provider_playlist_id,
                title=title,
                artwork_url=artwork_url,
                metadata=metadata or {},
                added_at=now,
            )
            .on_conflict_do_update(
                constraint="uq_saved_playlists_user_provider_id",
                set_={
                    "title": title,
                    "artwork_url": artwork_url,
                    "metadata": metadata or {},
                    "added_at": now,
                },
            )
            .returning(SavedPlaylist)
        )
        return (await self.session.execute(stmt, execution_options={"populate_existing": True})).scalar_one()

    async def list_saved_playlists(
        self, user_id: uuid.UUID, page: int, page_size: int
    ) -> tuple[list[SavedPlaylist], int]:
        total = (
            await self.session.execute(
                select(func.count(SavedPlaylist.id)).where(SavedPlaylist.user_id == user_id)
            )
        ).scalar_one()
        stmt = (
            select(SavedPlaylist)
            .where(SavedPlaylist.user_id == user_id)
            .order_by(SavedPlaylist.added_at.desc())
            .offset((page - 1) * page_size)
            .limit(page_size)
        )
        return list((await self.session.execute(stmt)).scalars().all()), int(total)

    async def remove_saved_playlist(self, user_id: uuid.UUID, playlist_row_id: uuid.UUID) -> bool:
        res = await self.session.execute(
            delete(SavedPlaylist).where(
                SavedPlaylist.user_id == user_id, SavedPlaylist.id == playlist_row_id
            )
        )
        return (res.rowcount or 0) > 0

    async def create_user_playlist(
        self, user_id: uuid.UUID, *, name: str, description: str | None, is_public: bool
    ) -> UserPlaylist:
        now = datetime.now(timezone.utc)
        pl = UserPlaylist(
            id=uuid.uuid4(),
            user_id=user_id,
            name=name,
            description=description,
            is_public=is_public,
            created_at=now,
            updated_at=now,
        )
        self.session.add(pl)
        await self.session.flush()
        return await self.get_user_playlist(user_id, pl.id)  # type: ignore[return-value]

    async def get_user_playlist(self, user_id: uuid.UUID, playlist_id: uuid.UUID) -> UserPlaylist | None:
        stmt = (
            select(UserPlaylist)
            .options(selectinload(UserPlaylist.items).selectinload(UserPlaylistSong.song))
            .where(UserPlaylist.id == playlist_id, UserPlaylist.user_id == user_id)
            .execution_options(populate_existing=True)
        )
        return (await self.session.execute(stmt)).scalar_one_or_none()

    async def list_user_playlists(self, user_id: uuid.UUID) -> list[UserPlaylist]:
        stmt = (
            select(UserPlaylist)
            .options(selectinload(UserPlaylist.items).selectinload(UserPlaylistSong.song))
            .where(UserPlaylist.user_id == user_id)
            .order_by(UserPlaylist.updated_at.desc())
        )
        return list((await self.session.execute(stmt)).scalars().all())

    async def add_song_to_playlist(self, playlist_id: uuid.UUID, song_id: uuid.UUID) -> None:
        max_pos = (
            await self.session.execute(
                select(func.coalesce(func.max(UserPlaylistSong.position), -1)).where(
                    UserPlaylistSong.playlist_id == playlist_id
                )
            )
        ).scalar_one()
        stmt = (
            pg_insert(UserPlaylistSong)
            .values(
                id=uuid.uuid4(),
                playlist_id=playlist_id,
                song_id=song_id,
                position=int(max_pos) + 1,
                added_at=datetime.now(timezone.utc),
            )
            .on_conflict_do_nothing(constraint="uq_user_playlist_songs_playlist_song")
        )
        await self.session.execute(stmt)

    async def remove_song_from_playlist(self, playlist_id: uuid.UUID, song_id: uuid.UUID) -> bool:
        res = await self.session.execute(
            delete(UserPlaylistSong).where(
                UserPlaylistSong.playlist_id == playlist_id,
                UserPlaylistSong.song_id == song_id,
            )
        )
        return (res.rowcount or 0) > 0

    async def delete_user_playlist(self, user_id: uuid.UUID, playlist_id: uuid.UUID) -> bool:
        res = await self.session.execute(
            delete(UserPlaylist).where(
                UserPlaylist.user_id == user_id, UserPlaylist.id == playlist_id
            )
        )
        return (res.rowcount or 0) > 0
