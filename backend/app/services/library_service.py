import uuid

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import AppError, NotFoundError
from app.repositories.library_repository import LibraryRepository
from app.repositories.music_repository import MusicRepository
from app.schemas.common import MessageResponse, PaginatedResponse, PaginationMeta
from app.schemas.library import (
    CreateUserPlaylistRequest,
    SaveAlbumRequest,
    SaveArtistRequest,
    SavedAlbumResponse,
    SavedArtistResponse,
    SavedPlaylistResponse,
    SavedSongResponse,
    SavePlaylistRequest,
    SaveSongRequest,
    UserPlaylistResponse,
)
from app.schemas.playback import PlaybackSongSummary


class LibraryService:
    def __init__(self, session: AsyncSession) -> None:
        self.session = session
        self.repo = LibraryRepository(session)
        self.music_repo = MusicRepository(session)

    async def save_song(self, user_id: uuid.UUID, payload: SaveSongRequest) -> SavedSongResponse:
        if payload.song_id is not None:
            song = await self.music_repo.get_song_by_id(payload.song_id)
            if song is None:
                raise NotFoundError("Song not found.")
        elif payload.provider_song_id:
            song = await self.music_repo.upsert_song(
                provider=payload.provider,
                provider_song_id=payload.provider_song_id,
                title=payload.title or payload.provider_song_id,
                artist_name=payload.artist_name,
                album_name=payload.album_name,
                album_id=payload.album_id,
                language=payload.language,
                genre=payload.genre,
                duration=payload.duration_seconds,
                artwork_url=payload.artwork_url,
            )
        else:
            raise AppError("Either song_id or provider_song_id is required.", error_code="missing_song_identifier")

        entry = await self.repo.upsert_song(user_id, song.id, is_favorite=payload.is_favorite)
        await self.session.commit()
        return SavedSongResponse(
            id=entry.id,
            song_id=entry.song_id,
            is_favorite=entry.is_favorite,
            added_at=entry.added_at,
            song=PlaybackSongSummary.model_validate(entry.song),
        )

    async def list_songs(
        self, user_id: uuid.UUID, *, favorites_only: bool, page: int, page_size: int
    ) -> PaginatedResponse[SavedSongResponse]:
        rows, total = await self.repo.list_songs(
            user_id, favorites_only=favorites_only, page=page, page_size=page_size
        )
        return PaginatedResponse(
            items=[
                SavedSongResponse(
                    id=r.id,
                    song_id=r.song_id,
                    is_favorite=r.is_favorite,
                    added_at=r.added_at,
                    song=PlaybackSongSummary.model_validate(r.song),
                )
                for r in rows
                if r.song is not None
            ],
            pagination=PaginationMeta(
                page=page, page_size=page_size, total=total, has_next=(page * page_size) < total
            ),
        )

    async def remove_song(self, user_id: uuid.UUID, song_id: uuid.UUID) -> MessageResponse:
        removed = await self.repo.remove_song(user_id, song_id)
        if not removed:
            raise NotFoundError("Saved song not found.")
        await self.session.commit()
        return MessageResponse(message="Song removed from library.", deleted_count=1)

    async def save_album(self, user_id: uuid.UUID, payload: SaveAlbumRequest) -> SavedAlbumResponse:
        row = await self.repo.upsert_album(
            user_id=user_id,
            provider=payload.provider,
            provider_album_id=payload.provider_album_id,
            title=payload.title,
            artist_name=payload.artist_name,
            artwork_url=payload.artwork_url,
            metadata=payload.metadata,
        )
        await self.session.commit()
        return SavedAlbumResponse.model_validate(row)

    async def list_albums(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> PaginatedResponse[SavedAlbumResponse]:
        rows, total = await self.repo.list_albums(user_id, page=page, page_size=page_size)
        return PaginatedResponse(
            items=[SavedAlbumResponse.model_validate(r) for r in rows],
            pagination=PaginationMeta(
                page=page, page_size=page_size, total=total, has_next=(page * page_size) < total
            ),
        )

    async def remove_album(self, user_id: uuid.UUID, album_row_id: uuid.UUID) -> MessageResponse:
        if not await self.repo.remove_album(user_id, album_row_id):
            raise NotFoundError("Saved album not found.")
        await self.session.commit()
        return MessageResponse(message="Album removed from library.", deleted_count=1)

    async def save_artist(self, user_id: uuid.UUID, payload: SaveArtistRequest) -> SavedArtistResponse:
        row = await self.repo.upsert_artist(
            user_id=user_id,
            provider=payload.provider,
            provider_artist_id=payload.provider_artist_id,
            name=payload.name,
            artwork_url=payload.artwork_url,
            metadata=payload.metadata,
        )
        await self.session.commit()
        return SavedArtistResponse.model_validate(row)

    async def list_artists(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> PaginatedResponse[SavedArtistResponse]:
        rows, total = await self.repo.list_artists(user_id, page=page, page_size=page_size)
        return PaginatedResponse(
            items=[SavedArtistResponse.model_validate(r) for r in rows],
            pagination=PaginationMeta(
                page=page, page_size=page_size, total=total, has_next=(page * page_size) < total
            ),
        )

    async def remove_artist(self, user_id: uuid.UUID, artist_row_id: uuid.UUID) -> MessageResponse:
        if not await self.repo.remove_artist(user_id, artist_row_id):
            raise NotFoundError("Saved artist not found.")
        await self.session.commit()
        return MessageResponse(message="Artist removed from library.", deleted_count=1)

    async def save_playlist(self, user_id: uuid.UUID, payload: SavePlaylistRequest) -> SavedPlaylistResponse:
        row = await self.repo.upsert_saved_playlist(
            user_id=user_id,
            provider=payload.provider,
            provider_playlist_id=payload.provider_playlist_id,
            title=payload.title,
            artwork_url=payload.artwork_url,
            metadata=payload.metadata,
        )
        await self.session.commit()
        return SavedPlaylistResponse.model_validate(row)

    async def list_saved_playlists(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> PaginatedResponse[SavedPlaylistResponse]:
        rows, total = await self.repo.list_saved_playlists(user_id, page=page, page_size=page_size)
        return PaginatedResponse(
            items=[SavedPlaylistResponse.model_validate(r) for r in rows],
            pagination=PaginationMeta(
                page=page, page_size=page_size, total=total, has_next=(page * page_size) < total
            ),
        )

    async def remove_saved_playlist(self, user_id: uuid.UUID, playlist_row_id: uuid.UUID) -> MessageResponse:
        if not await self.repo.remove_saved_playlist(user_id, playlist_row_id):
            raise NotFoundError("Saved playlist not found.")
        await self.session.commit()
        return MessageResponse(message="Playlist removed from library.", deleted_count=1)

    @staticmethod
    def _serialize_playlist(pl) -> UserPlaylistResponse:
        songs = [PlaybackSongSummary.model_validate(item.song) for item in pl.items if item.song is not None]
        return UserPlaylistResponse(
            id=pl.id,
            name=pl.name,
            description=pl.description,
            is_public=pl.is_public,
            song_count=len(songs),
            songs=songs,
            created_at=pl.created_at,
            updated_at=pl.updated_at,
        )

    async def create_user_playlist(
        self, user_id: uuid.UUID, payload: CreateUserPlaylistRequest
    ) -> UserPlaylistResponse:
        pl = await self.repo.create_user_playlist(
            user_id, name=payload.name, description=payload.description, is_public=payload.is_public
        )
        await self.session.commit()
        return self._serialize_playlist(pl)

    async def list_user_playlists(self, user_id: uuid.UUID) -> list[UserPlaylistResponse]:
        playlists = await self.repo.list_user_playlists(user_id)
        return [self._serialize_playlist(pl) for pl in playlists]

    async def add_song_to_playlist(
        self, user_id: uuid.UUID, playlist_id: uuid.UUID, song_id: uuid.UUID
    ) -> UserPlaylistResponse:
        pl = await self.repo.get_user_playlist(user_id, playlist_id)
        if pl is None:
            raise NotFoundError("Playlist not found.")
        song = await self.music_repo.get_song_by_id(song_id)
        if song is None:
            raise NotFoundError("Song not found.")
        await self.repo.add_song_to_playlist(playlist_id, song_id)
        await self.session.commit()
        updated = await self.repo.get_user_playlist(user_id, playlist_id)
        assert updated is not None
        return self._serialize_playlist(updated)

    async def remove_song_from_playlist(
        self, user_id: uuid.UUID, playlist_id: uuid.UUID, song_id: uuid.UUID
    ) -> MessageResponse:
        pl = await self.repo.get_user_playlist(user_id, playlist_id)
        if pl is None:
            raise NotFoundError("Playlist not found.")
        if not await self.repo.remove_song_from_playlist(playlist_id, song_id):
            raise NotFoundError("Song not found in playlist.")
        await self.session.commit()
        return MessageResponse(message="Song removed from playlist.", deleted_count=1)

    async def delete_user_playlist(self, user_id: uuid.UUID, playlist_id: uuid.UUID) -> MessageResponse:
        if not await self.repo.delete_user_playlist(user_id, playlist_id):
            raise NotFoundError("Playlist not found.")
        await self.session.commit()
        return MessageResponse(message="Playlist deleted.", deleted_count=1)
