from typing import Literal

from fastapi import APIRouter, Depends, Path, Query
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db_session
from app.core.deps import get_gaanapy_client, get_optional_user
from app.integrations.gaanapy_client import GaanaPyClient
from app.models.user import User
from app.schemas.music import (
    MusicSearchResponse,
    NewReleasesResponse,
    NormalizedAlbum,
    NormalizedArtist,
    NormalizedPlaylist,
    NormalizedSong,
)
from app.services.music_service import MusicService

router = APIRouter(prefix="/music", tags=["Music Catalog (GaanaPy)"])


@router.get(
    "/search",
    response_model=MusicSearchResponse,
    summary="Search songs, albums, and artists via GaanaPy (saves search history when authenticated)",
)
async def search_music(
    q: str = Query(..., min_length=1, max_length=200, description="Search query"),
    search_type: Literal["all", "songs", "albums", "artists"] = Query(default="all", alias="type"),
    page: int = Query(default=1, ge=1, le=50),
    page_size: int = Query(default=20, ge=1, le=100),
    current_user: User | None = Depends(get_optional_user),
    session: AsyncSession = Depends(get_db_session),
    provider: GaanaPyClient = Depends(get_gaanapy_client),
) -> MusicSearchResponse:
    service = MusicService(session, provider)
    return await service.search(
        query=q.strip(),
        search_type=search_type,
        page=page,
        page_size=page_size,
        user_id=current_user.id if current_user else None,
    )


@router.get(
    "/songs/{song_id}",
    response_model=NormalizedSong,
    summary="Get song details by internal UUID or Gaana seokey",
)
async def get_song(
    song_id: str = Path(..., min_length=1, max_length=200),
    session: AsyncSession = Depends(get_db_session),
    provider: GaanaPyClient = Depends(get_gaanapy_client),
) -> NormalizedSong:
    return await MusicService(session, provider).get_song(song_id)


@router.get(
    "/albums/{album_id}",
    response_model=NormalizedAlbum,
    summary="Get album details and tracks by Gaana seokey",
)
async def get_album(
    album_id: str = Path(..., min_length=1, max_length=200, pattern=r"^[a-zA-Z0-9\-]+$"),
    session: AsyncSession = Depends(get_db_session),
    provider: GaanaPyClient = Depends(get_gaanapy_client),
) -> NormalizedAlbum:
    return await MusicService(session, provider).get_album(album_id)


@router.get(
    "/artists/{artist_id}",
    response_model=NormalizedArtist,
    summary="Get artist details and paginated top tracks by Gaana seokey",
)
async def get_artist(
    artist_id: str = Path(..., min_length=1, max_length=200, pattern=r"^[a-zA-Z0-9\-]+$"),
    page: int = Query(default=1, ge=1, le=100),
    page_size: int = Query(default=20, ge=1, le=100),
    session: AsyncSession = Depends(get_db_session),
    provider: GaanaPyClient = Depends(get_gaanapy_client),
) -> NormalizedArtist:
    return await MusicService(session, provider).get_artist(artist_id, limit=page_size, page=page)


@router.get(
    "/playlists/{playlist_id}",
    response_model=NormalizedPlaylist,
    summary="Get playlist details and tracks by Gaana seokey",
)
async def get_playlist(
    playlist_id: str = Path(..., min_length=1, max_length=200, pattern=r"^[a-zA-Z0-9\-]+$"),
    session: AsyncSession = Depends(get_db_session),
    provider: GaanaPyClient = Depends(get_gaanapy_client),
) -> NormalizedPlaylist:
    return await MusicService(session, provider).get_playlist(playlist_id)


@router.get(
    "/trending",
    response_model=list[NormalizedSong],
    summary="Get trending tracks for a language",
)
async def get_trending(
    language: str = Query(default="Hindi", min_length=2, max_length=50, pattern=r"^[a-zA-Z]+(?:\s[a-zA-Z]+)*$"),
    page: int = Query(default=1, ge=1, le=20),
    page_size: int = Query(default=20, ge=1, le=100),
    session: AsyncSession = Depends(get_db_session),
    provider: GaanaPyClient = Depends(get_gaanapy_client),
) -> list[NormalizedSong]:
    return await MusicService(session, provider).get_trending(language, page=page, page_size=page_size)


@router.get(
    "/new-releases",
    response_model=NewReleasesResponse,
    summary="Get new release tracks and albums for a language",
)
async def get_new_releases(
    language: str = Query(default="Hindi", min_length=2, max_length=50, pattern=r"^[a-zA-Z]+(?:\s[a-zA-Z]+)*$"),
    page: int = Query(default=1, ge=1, le=20),
    page_size: int = Query(default=20, ge=1, le=100),
    session: AsyncSession = Depends(get_db_session),
    provider: GaanaPyClient = Depends(get_gaanapy_client),
) -> NewReleasesResponse:
    return await MusicService(session, provider).get_new_releases(language, page=page, page_size=page_size)
