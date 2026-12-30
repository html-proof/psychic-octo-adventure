import uuid

from sqlalchemy.ext.asyncio import AsyncSession

from app.integrations.gaanapy_client import GaanaPyClient
from app.repositories.history_repository import HistoryRepository
from app.repositories.music_repository import MusicRepository
from app.schemas.music import (
    MusicSearchResponse,
    NewReleasesResponse,
    NormalizedAlbum,
    NormalizedArtist,
    NormalizedPlaylist,
    NormalizedSong,
)


class MusicService:
    def __init__(self, session: AsyncSession, provider_client: GaanaPyClient) -> None:
        self.session = session
        self.provider = provider_client
        self.music_repo = MusicRepository(session)
        self.history_repo = HistoryRepository(session)

    async def _persist_songs(self, songs: list[NormalizedSong]) -> list[NormalizedSong]:
        persisted: list[NormalizedSong] = []
        for song in songs:
            row = await self.music_repo.upsert_song(
                provider=song.provider,
                provider_song_id=song.provider_song_id,
                title=song.title,
                artist_name=song.artist_name,
                album_name=song.album_name,
                album_id=song.album_id,
                language=song.language,
                genre=song.genre,
                duration=song.duration_seconds,
                artwork_url=song.artwork_url,
                metadata=song.metadata,
            )
            persisted.append(song.model_copy(update={"id": row.id}))
        return persisted

    async def search(
        self,
        *,
        query: str,
        search_type: str = "all",
        page: int = 1,
        page_size: int = 20,
        user_id: uuid.UUID | None = None,
    ) -> MusicSearchResponse:
        fetch_limit = min(page * page_size + 1, 100)
        offset = (page - 1) * page_size

        songs: list[NormalizedSong] = []
        albums: list[NormalizedAlbum] = []
        artists: list[NormalizedArtist] = []

        if search_type in ("all", "songs"):
            songs = await self.provider.search_songs(query, limit=fetch_limit)
            songs = await self._persist_songs(songs)

        if search_type in ("all", "albums"):
            albums = await self.provider.search_albums(query, limit=fetch_limit)

        if search_type in ("all", "artists"):
            artists = await self.provider.search_artists(query, limit=fetch_limit)

        raw_total = len(songs) + len(albums) + len(artists)
        page_songs = songs[offset : offset + page_size] if search_type in ("all", "songs") else []
        page_albums = albums[offset : offset + page_size] if search_type in ("all", "albums") else []
        page_artists = artists[offset : offset + page_size] if search_type in ("all", "artists") else []

        has_next = (
            len(songs) > offset + page_size
            or len(albums) > offset + page_size
            or len(artists) > offset + page_size
        )

        if user_id is not None:
            await self.history_repo.add_search_history(
                user_id=user_id,
                search_query=query,
                search_type=search_type,
                results_count=raw_total,
            )
        await self.session.commit()

        return MusicSearchResponse(
            query=query,
            search_type=search_type,
            page=page,
            page_size=page_size,
            total=raw_total,
            has_next=has_next,
            songs=page_songs,
            albums=page_albums,
            artists=page_artists,
        )

    async def get_song(self, song_id_or_seokey: str) -> NormalizedSong:
        # Support resolving by internal UUID first, else Gaana seokey
        try:
            parsed_uuid = uuid.UUID(song_id_or_seokey)
        except ValueError:
            parsed_uuid = None

        if parsed_uuid is not None:
            row = await self.music_repo.get_song_by_id(parsed_uuid)
            if row is not None:
                return NormalizedSong(
                    id=row.id,
                    provider=row.provider,
                    provider_song_id=row.provider_song_id,
                    title=row.title,
                    artist_name=row.artist_name,
                    album_name=row.album_name,
                    album_id=row.album_id,
                    language=row.language,
                    genre=row.genre,
                    duration_seconds=row.duration,
                    artwork_url=row.artwork_url,
                    metadata=row.song_metadata or {},
                )

        song = await self.provider.get_song(song_id_or_seokey)
        persisted = await self._persist_songs([song])
        await self.session.commit()
        return persisted[0]

    async def get_album(self, album_seokey: str) -> NormalizedAlbum:
        album = await self.provider.get_album(album_seokey)
        if album.tracks:
            persisted_tracks = await self._persist_songs(album.tracks)
            await self.session.commit()
            album = album.model_copy(update={"tracks": persisted_tracks})
        return album

    async def get_artist(self, artist_seokey: str, *, limit: int = 20, page: int = 1) -> NormalizedArtist:
        artist = await self.provider.get_artist(artist_seokey, limit=limit, page=page)
        if artist.top_tracks:
            persisted_tracks = await self._persist_songs(artist.top_tracks)
            await self.session.commit()
            artist = artist.model_copy(update={"top_tracks": persisted_tracks})
        return artist

    async def get_playlist(self, playlist_seokey: str) -> NormalizedPlaylist:
        playlist = await self.provider.get_playlist(playlist_seokey)
        if playlist.tracks:
            persisted_tracks = await self._persist_songs(playlist.tracks)
            await self.session.commit()
            playlist = playlist.model_copy(update={"tracks": persisted_tracks})
        return playlist

    async def get_trending(self, language: str, *, page: int = 1, page_size: int = 20) -> list[NormalizedSong]:
        fetch_limit = min(page * page_size, 100)
        offset = (page - 1) * page_size
        songs = await self.provider.get_trending(language, limit=fetch_limit)
        if songs:
            songs = await self._persist_songs(songs)
            await self.session.commit()
        return songs[offset : offset + page_size]

    async def get_new_releases(
        self, language: str, *, page: int = 1, page_size: int = 20
    ) -> NewReleasesResponse:
        fetch_limit = min(page * page_size, 100)
        offset = (page - 1) * page_size
        tracks, albums = await self.provider.get_new_releases(language, limit=fetch_limit)
        if tracks:
            tracks = await self._persist_songs(tracks)
            await self.session.commit()
        return NewReleasesResponse(
            language=language,
            page=page,
            page_size=page_size,
            tracks=tracks[offset : offset + page_size],
            albums=albums[offset : offset + page_size],
        )
