from uuid import UUID

from fastapi import APIRouter, Depends, Query, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db_session
from app.core.deps import get_current_user
from app.models.user import User
from app.schemas.common import MessageResponse, PaginatedResponse
from app.schemas.library import (
    AddPlaylistSongRequest,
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
from app.services.library_service import LibraryService

router = APIRouter(prefix="/library", tags=["User Library"])


@router.post("/songs", response_model=SavedSongResponse, status_code=status.HTTP_201_CREATED)
async def save_song(
    payload: SaveSongRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> SavedSongResponse:
    return await LibraryService(session).save_song(current_user.id, payload)


@router.get("/songs", response_model=PaginatedResponse[SavedSongResponse])
async def list_saved_songs(
    favorites_only: bool = Query(default=False),
    page: int = Query(default=1, ge=1, le=500),
    page_size: int = Query(default=20, ge=1, le=100),
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> PaginatedResponse[SavedSongResponse]:
    return await LibraryService(session).list_songs(
        current_user.id, favorites_only=favorites_only, page=page, page_size=page_size
    )


@router.delete("/songs/{song_id}", response_model=MessageResponse)
async def remove_saved_song(
    song_id: UUID,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> MessageResponse:
    return await LibraryService(session).remove_song(current_user.id, song_id)


@router.post("/albums", response_model=SavedAlbumResponse, status_code=status.HTTP_201_CREATED)
async def save_album(
    payload: SaveAlbumRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> SavedAlbumResponse:
    return await LibraryService(session).save_album(current_user.id, payload)


@router.get("/albums", response_model=PaginatedResponse[SavedAlbumResponse])
async def list_saved_albums(
    page: int = Query(default=1, ge=1, le=500),
    page_size: int = Query(default=20, ge=1, le=100),
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> PaginatedResponse[SavedAlbumResponse]:
    return await LibraryService(session).list_albums(current_user.id, page=page, page_size=page_size)


@router.delete("/albums/{album_row_id}", response_model=MessageResponse)
async def remove_saved_album(
    album_row_id: UUID,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> MessageResponse:
    return await LibraryService(session).remove_album(current_user.id, album_row_id)


@router.post("/artists", response_model=SavedArtistResponse, status_code=status.HTTP_201_CREATED)
async def save_artist(
    payload: SaveArtistRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> SavedArtistResponse:
    return await LibraryService(session).save_artist(current_user.id, payload)


@router.get("/artists", response_model=PaginatedResponse[SavedArtistResponse])
async def list_saved_artists(
    page: int = Query(default=1, ge=1, le=500),
    page_size: int = Query(default=20, ge=1, le=100),
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> PaginatedResponse[SavedArtistResponse]:
    return await LibraryService(session).list_artists(current_user.id, page=page, page_size=page_size)


@router.delete("/artists/{artist_row_id}", response_model=MessageResponse)
async def remove_saved_artist(
    artist_row_id: UUID,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> MessageResponse:
    return await LibraryService(session).remove_artist(current_user.id, artist_row_id)


@router.post("/playlists/saved", response_model=SavedPlaylistResponse, status_code=status.HTTP_201_CREATED)
async def save_provider_playlist(
    payload: SavePlaylistRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> SavedPlaylistResponse:
    return await LibraryService(session).save_playlist(current_user.id, payload)


@router.get("/playlists/saved", response_model=PaginatedResponse[SavedPlaylistResponse])
async def list_saved_playlists(
    page: int = Query(default=1, ge=1, le=500),
    page_size: int = Query(default=20, ge=1, le=100),
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> PaginatedResponse[SavedPlaylistResponse]:
    return await LibraryService(session).list_saved_playlists(current_user.id, page=page, page_size=page_size)


@router.delete("/playlists/saved/{playlist_row_id}", response_model=MessageResponse)
async def remove_saved_playlist(
    playlist_row_id: UUID,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> MessageResponse:
    return await LibraryService(session).remove_saved_playlist(current_user.id, playlist_row_id)


@router.post("/playlists", response_model=UserPlaylistResponse, status_code=status.HTTP_201_CREATED)
async def create_user_playlist(
    payload: CreateUserPlaylistRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> UserPlaylistResponse:
    return await LibraryService(session).create_user_playlist(current_user.id, payload)


@router.get("/playlists", response_model=list[UserPlaylistResponse])
async def list_user_playlists(
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> list[UserPlaylistResponse]:
    return await LibraryService(session).list_user_playlists(current_user.id)


@router.post("/playlists/{playlist_id}/songs", response_model=UserPlaylistResponse)
async def add_song_to_user_playlist(
    playlist_id: UUID,
    payload: AddPlaylistSongRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> UserPlaylistResponse:
    return await LibraryService(session).add_song_to_playlist(current_user.id, playlist_id, payload.song_id)


@router.delete("/playlists/{playlist_id}/songs/{song_id}", response_model=MessageResponse)
async def remove_song_from_user_playlist(
    playlist_id: UUID,
    song_id: UUID,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> MessageResponse:
    return await LibraryService(session).remove_song_from_playlist(current_user.id, playlist_id, song_id)


@router.delete("/playlists/{playlist_id}", response_model=MessageResponse)
async def delete_user_playlist(
    playlist_id: UUID,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> MessageResponse:
    return await LibraryService(session).delete_user_playlist(current_user.id, playlist_id)
