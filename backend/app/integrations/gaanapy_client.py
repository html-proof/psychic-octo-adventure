import asyncio
import logging
import socket
import sys
from pathlib import Path
from typing import Any
from urllib.parse import quote_plus

import aiohttp

from app.core.cache import CacheBackend
from app.core.exceptions import NotFoundError, UpstreamProviderError, UpstreamTimeoutError
from app.schemas.music import (
    ArtworkUrls,
    NormalizedAlbum,
    NormalizedArtist,
    NormalizedPlaylist,
    NormalizedSong,
    StreamUrls,
)

# Ensure repo root (containing `api/gaanapy.py`) is importable without modifying existing GaanaPy code.
_REPO_ROOT = str(Path(__file__).resolve().parents[3])
if _REPO_ROOT not in sys.path:
    sys.path.insert(0, _REPO_ROOT)

from api.gaanapy import GaanaPy  # noqa: E402

logger = logging.getLogger(__name__)


def _to_int_or_none(value: Any) -> int | None:
    if value is None or value == "":
        return None
    try:
        parsed = int(float(str(value).strip()))
        return parsed if parsed >= 0 else None
    except (ValueError, TypeError):
        return None


def _pick_artwork(raw_images: Any) -> tuple[str | None, ArtworkUrls]:
    urls = (raw_images or {}).get("urls", {}) if isinstance(raw_images, dict) else {}
    large = urls.get("large_artwork") or None
    medium = urls.get("medium_artwork") or None
    small = urls.get("small_artwork") or None
    primary = large or medium or small
    return primary, ArtworkUrls(large=large, medium=medium, small=small)


def _pick_streams(raw_streams: Any) -> StreamUrls:
    urls = (raw_streams or {}).get("urls", {}) if isinstance(raw_streams, dict) else {}
    return StreamUrls(
        very_high_quality=urls.get("very_high_quality") or None,
        high_quality=urls.get("high_quality") or None,
        medium_quality=urls.get("medium_quality") or None,
        low_quality=urls.get("low_quality") or None,
    )


class GaanaPyClient:
    """
    Anti-corruption layer wrapping the existing GaanaPy library.

    Responsibilities:
    - Manage GaanaPy aiohttp session lifecycle
    - Apply request timeouts and isolate upstream errors (never leak internals)
    - Normalize raw GaanaPy dicts into Pydantic schemas
    - Cache read-heavy discovery/detail responses in Redis (or memory fallback)
    """

    def __init__(
        self,
        *,
        provider: str = "gaana",
        timeout_seconds: float = 20.0,
        cache: CacheBackend | None = None,
        gaanapy_instance: GaanaPy | None = None,
    ) -> None:
        self.provider = provider
        self.timeout_seconds = timeout_seconds
        self.cache = cache
        self._client: GaanaPy | None = gaanapy_instance
        self._owns_client = gaanapy_instance is None

    async def start(self) -> None:
        if self._client is None:
            self._client = GaanaPy()
            # Prefer IPv4 + standard JSON headers so Windows/Linux hosts don't stall on IPv6 routes.
            old_session = getattr(self._client, "aiohttp", None)
            if old_session is not None and not old_session.closed:
                await old_session.close()
            self._client.aiohttp = aiohttp.ClientSession(
                connector=aiohttp.TCPConnector(family=socket.AF_INET),
                timeout=aiohttp.ClientTimeout(total=self.timeout_seconds),
                headers={
                    "Accept": "application/json",
                    "User-Agent": (
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                    ),
                    "Origin": "https://gaana.com",
                    "Referer": "https://gaana.com/",
                },
            )
            self._owns_client = True

    async def close(self) -> None:
        if self._owns_client and self._client is not None and hasattr(self._client, "aiohttp"):
            try:
                await self._client.aiohttp.close()
            except Exception:
                pass
            self._client = None

    def _ensure_client(self) -> GaanaPy:
        if self._client is None:
            self._client = GaanaPy()
            self._owns_client = True
        return self._client

    async def _call(self, coro, *, context: str) -> Any:
        try:
            return await asyncio.wait_for(coro, timeout=self.timeout_seconds)
        except asyncio.TimeoutError:
            logger.warning("GaanaPy timeout during %s", context)
            raise UpstreamTimeoutError()
        except (NotFoundError, UpstreamProviderError, UpstreamTimeoutError):
            raise
        except Exception as exc:
            logger.warning("GaanaPy failure during %s (%s)", context, type(exc).__name__)
            raise UpstreamProviderError()

    def normalize_song(self, raw: dict[str, Any]) -> NormalizedSong | None:
        seokey = raw.get("seokey") or raw.get("track_id")
        if not seokey:
            return None
        primary_art, artwork = _pick_artwork(raw.get("images"))
        streams = _pick_streams(raw.get("stream_urls"))
        return NormalizedSong(
            provider=self.provider,
            provider_song_id=str(seokey),
            track_id=str(raw["track_id"]) if raw.get("track_id") else None,
            title=str(raw.get("title") or seokey),
            artist_name=raw.get("artists") or None,
            artist_ids=raw.get("artist_ids") or None,
            artist_seokeys=raw.get("artist_seokeys") or None,
            album_name=raw.get("album") or None,
            album_id=str(raw["album_id"]) if raw.get("album_id") else None,
            album_seokey=raw.get("album_seokey") or None,
            language=raw.get("language") or None,
            genre=raw.get("genres") or None,
            duration_seconds=_to_int_or_none(raw.get("duration")),
            is_explicit=bool(raw.get("is_explicit", False)),
            release_date=raw.get("release_date") or None,
            play_count=raw.get("play_count") if raw.get("play_count") != "" else None,
            artwork_url=primary_art,
            artwork=artwork,
            stream_urls=streams,
            song_url=raw.get("song_url") or None,
            metadata={
                "track_id": raw.get("track_id") or None,
                "artist_ids": raw.get("artist_ids") or None,
                "artist_seokeys": raw.get("artist_seokeys") or None,
                "album_seokey": raw.get("album_seokey") or None,
                "is_explicit": bool(raw.get("is_explicit", False)),
                "label": raw.get("label") or None,
                "release_date": raw.get("release_date") or None,
                "popularity": raw.get("popularity") or None,
                "favorite_count": raw.get("favorite_count") or None,
                "song_url": raw.get("song_url") or None,
                "album_url": raw.get("album_url") or None,
                "artwork": artwork.model_dump(),
            },
        )

    def normalize_album(self, raw: dict[str, Any]) -> NormalizedAlbum | None:
        seokey = raw.get("seokey") or raw.get("album_id")
        if not seokey:
            return None
        primary_art, artwork = _pick_artwork(raw.get("images"))
        raw_tracks = raw.get("tracks")
        tracks: list[NormalizedSong] = []
        if isinstance(raw_tracks, list):
            for t in raw_tracks:
                if isinstance(t, dict) and "error" not in t:
                    ns = self.normalize_song(t)
                    if ns:
                        tracks.append(ns)
        return NormalizedAlbum(
            provider=self.provider,
            provider_album_id=str(seokey),
            album_id=str(raw["album_id"]) if raw.get("album_id") else None,
            title=str(raw.get("title") or seokey),
            artist_name=raw.get("artists") or None,
            artist_ids=raw.get("artist_ids") or None,
            artist_seokeys=raw.get("artist_seokeys") or None,
            language=raw.get("language") or None,
            label=raw.get("label") or None,
            duration_seconds=_to_int_or_none(raw.get("duration")),
            track_count=_to_int_or_none(raw.get("track_count")),
            release_date=raw.get("release_date") or None,
            artwork_url=primary_art,
            artwork=artwork,
            album_url=raw.get("album_url") or None,
            tracks=tracks,
        )

    def normalize_artist(self, raw: dict[str, Any]) -> NormalizedArtist | None:
        seokey = raw.get("seokey") or raw.get("artist_id")
        if not seokey:
            return None
        primary_art, artwork = _pick_artwork(raw.get("images"))
        raw_tracks = raw.get("top_tracks")
        top_tracks: list[NormalizedSong] = []
        if isinstance(raw_tracks, list):
            for t in raw_tracks:
                if isinstance(t, dict) and "error" not in t:
                    ns = self.normalize_song(t)
                    if ns:
                        top_tracks.append(ns)
        return NormalizedArtist(
            provider=self.provider,
            provider_artist_id=str(seokey),
            artist_id=str(raw["artist_id"]) if raw.get("artist_id") else None,
            name=str(raw.get("name") or seokey),
            song_count=raw.get("song_count") if raw.get("song_count") != "" else None,
            album_count=raw.get("album_count") if raw.get("album_count") != "" else None,
            favorite_count=raw.get("favorite_count") if raw.get("favorite_count") != "" else None,
            artwork_url=primary_art,
            artwork=artwork,
            artist_url=raw.get("artist_url") or None,
            top_tracks=top_tracks,
            total_tracks=_to_int_or_none(raw.get("total_tracks")),
        )

    async def _cache_get(self, key: str) -> Any | None:
        return await self.cache.get_json(key) if self.cache else None

    async def _cache_set(self, key: str, value: Any, ttl: int = 300) -> None:
        if self.cache:
            await self.cache.set_json(key, value, ttl_seconds=ttl)

    async def _normalize_search_fallback_item(self, item: dict[str, Any]) -> NormalizedSong | None:
        seokey = item.get("seo") or item.get("seokey") or item.get("id")
        if not seokey:
            return None
        artwork = item.get("aw") or item.get("artwork") or None
        large = artwork.replace("size_m", "size_l") if isinstance(artwork, str) else None
        small = artwork.replace("size_m", "size_s") if isinstance(artwork, str) else None
        tags = item.get("tags")
        genre = ", ".join(str(t) for t in tags[:3]) if isinstance(tags, list) and tags else (item.get("cat") or None)
        lang_val = item.get("language")
        if not lang_val and isinstance(item.get("lang"), list) and item["lang"]:
            lang_val = item["lang"][0]
        artists_raw = item.get("sti")
        artist_name = (
            ", ".join(a.strip() for a in str(artists_raw).split(",") if a.strip())
            if artists_raw
            else None
        )
        return NormalizedSong(
            provider=self.provider,
            provider_song_id=str(seokey),
            track_id=str(item.get("id") or item.get("iid") or "") or None,
            title=str(item.get("ti") or item.get("name") or seokey),
            artist_name=artist_name,
            language=str(lang_val) if lang_val else None,
            genre=str(genre) if genre else None,
            is_explicit=bool(item.get("pw") == 1),
            artwork_url=large or artwork,
            artwork=ArtworkUrls(large=large, medium=artwork, small=small),
            song_url=f"https://gaana.com/song/{seokey}",
            metadata={
                "source": "gaana_search_summary",
                "track_id": str(item.get("id") or "") or None,
                "isrc": item.get("isrc") or None,
                "category": item.get("cat") or None,
                "tags": tags if isinstance(tags, list) else [],
                "stream_detail_available": False,
            },
        )

    async def _normalize_trending_fallback_item(self, client: GaanaPy, record: dict[str, Any]) -> NormalizedSong | None:
        if not isinstance(record, dict) or not (record.get("seokey") or record.get("entity_id")):
            return None
        formatted_raw = client._format_artist_track_record(record)
        formatted = await client.format_json_songs(formatted_raw)
        if not isinstance(formatted, dict) or "error" in formatted:
            return None
        song = self.normalize_song(formatted)
        if song is None:
            return None
        if not song.artist_name and isinstance(record.get("entity_info"), list):
            for info in record["entity_info"]:
                if isinstance(info, dict) and info.get("key") == "artist" and isinstance(info.get("value"), list):
                    names = [str(a.get("name")).strip() for a in info["value"] if isinstance(a, dict) and a.get("name")]
                    if names:
                        song = song.model_copy(update={"artist_name": ", ".join(names)})
                    break
        if not song.metadata:
            song = song.model_copy(update={"metadata": {}})
        song.metadata["source"] = "gaana_trending_summary"
        song.metadata["favorite_count"] = record.get("favorite_count")
        song.metadata["stream_detail_available"] = bool(song.stream_urls.medium_quality)
        return song

    async def search_songs(self, query: str, limit: int = 20) -> list[NormalizedSong]:
        cache_key = f"gaana:search:songs:{query.lower()}:{limit}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return [NormalizedSong.model_validate(item) for item in cached]

        client = self._ensure_client()
        encoded_query = quote_plus(query)
        raw_search = await self._call(
            client._safe_request("POST", client.api_endpoints.search_songs_url + encoded_query),
            context="search_songs",
        )
        if isinstance(raw_search, dict) and "error" in raw_search:
            return []

        gd = (raw_search.get("gr") or [{}])[0].get("gd", []) if isinstance(raw_search, dict) else []
        candidates = [item for item in gd[:limit] if isinstance(item, dict)]
        if not candidates:
            return []

        seokeys = [str(item["seo"]) for item in candidates if item.get("seo")]
        songs: list[NormalizedSong] = []
        if seokeys:
            # Try full track detail first (reuses GaanaPy directly).
            detailed = await self._call(client.get_track_info(seokeys), context="search_songs_detail")
            if isinstance(detailed, list) and detailed:
                songs = [
                    s for item in detailed
                    if isinstance(item, dict) and "error" not in item and (s := self.normalize_song(item))
                ]

        # If songDetail endpoint rejects requests (e.g., upstream 403), normalize 200 OK search summaries.
        if not songs:
            for item in candidates:
                ns = await self._normalize_search_fallback_item(item)
                if ns:
                    songs.append(ns)

        if songs:
            await self._cache_set(cache_key, [s.model_dump(mode="json") for s in songs], ttl=180)
        return songs

    async def search_albums(self, query: str, limit: int = 20) -> list[NormalizedAlbum]:
        cache_key = f"gaana:search:albums:{query.lower()}:{limit}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return [NormalizedAlbum.model_validate(item) for item in cached]

        client = self._ensure_client()
        raw = await self._call(client.search_albums(query, limit), context="search_albums")
        if isinstance(raw, dict) and "error" in raw:
            return []
        albums = [a for item in (raw or []) if isinstance(item, dict) and (a := self.normalize_album(item))]
        await self._cache_set(cache_key, [a.model_dump(mode="json") for a in albums], ttl=180)
        return albums

    async def search_artists(self, query: str, limit: int = 20) -> list[NormalizedArtist]:
        cache_key = f"gaana:search:artists:{query.lower()}:{limit}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return [NormalizedArtist.model_validate(item) for item in cached]

        client = self._ensure_client()
        raw = await self._call(client.search_artists(query, limit), context="search_artists")
        if isinstance(raw, dict) and "error" in raw:
            return []
        artists = [a for item in (raw or []) if isinstance(item, dict) and (a := self.normalize_artist(item))]
        await self._cache_set(cache_key, [a.model_dump(mode="json") for a in artists], ttl=180)
        return artists

    async def get_song(self, seokey: str) -> NormalizedSong:
        cache_key = f"gaana:song:{seokey}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return NormalizedSong.model_validate(cached)

        client = self._ensure_client()
        raw = await self._call(client.get_track_info([seokey]), context="get_song")
        if isinstance(raw, dict) and "error" in raw:
            raise NotFoundError("Song not found.")
        if not raw or not isinstance(raw, list):
            raise NotFoundError("Song not found.")
        song = self.normalize_song(raw[0])
        if song is None:
            raise NotFoundError("Song not found.")
        await self._cache_set(cache_key, song.model_dump(mode="json"), ttl=180)
        return song

    async def get_album(self, seokey: str) -> NormalizedAlbum:
        cache_key = f"gaana:album:{seokey}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return NormalizedAlbum.model_validate(cached)

        client = self._ensure_client()
        raw = await self._call(client.get_album_info([seokey], True), context="get_album")
        if isinstance(raw, dict) and "error" in raw:
            raise NotFoundError("Album not found.")
        if not raw or not isinstance(raw, list):
            raise NotFoundError("Album not found.")
        album = self.normalize_album(raw[0])
        if album is None:
            raise NotFoundError("Album not found.")
        await self._cache_set(cache_key, album.model_dump(mode="json"), ttl=300)
        return album

    async def get_artist(self, seokey: str, limit: int = 20, page: int = 1) -> NormalizedArtist:
        cache_key = f"gaana:artist:{seokey}:{limit}:{page}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return NormalizedArtist.model_validate(cached)

        client = self._ensure_client()
        raw = await self._call(client.get_artist_info([seokey], True, limit, page), context="get_artist")
        if isinstance(raw, dict) and "error" in raw:
            raise NotFoundError("Artist not found.")
        if not raw or not isinstance(raw, list):
            raise NotFoundError("Artist not found.")
        artist = self.normalize_artist(raw[0])
        if artist is None:
            raise NotFoundError("Artist not found.")
        await self._cache_set(cache_key, artist.model_dump(mode="json"), ttl=300)
        return artist

    async def get_playlist(self, seokey: str) -> NormalizedPlaylist:
        cache_key = f"gaana:playlist:{seokey}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return NormalizedPlaylist.model_validate(cached)

        client = self._ensure_client()
        raw = await self._call(client.get_playlist_info(seokey), context="get_playlist")
        if isinstance(raw, dict) and "error" in raw:
            raise NotFoundError("Playlist not found.")
        tracks = [s for item in (raw or []) if isinstance(item, dict) and (s := self.normalize_song(item))]
        if not tracks:
            raise NotFoundError("Playlist not found.")
        playlist = NormalizedPlaylist(
            provider=self.provider,
            provider_playlist_id=seokey,
            title=seokey.replace("-", " ").title(),
            playlist_url=f"https://gaana.com/playlist/{seokey}",
            artwork_url=tracks[0].artwork_url if tracks else None,
            track_count=len(tracks),
            tracks=tracks,
        )
        await self._cache_set(cache_key, playlist.model_dump(mode="json"), ttl=300)
        return playlist

    async def get_trending(self, language: str, limit: int = 20) -> list[NormalizedSong]:
        cache_key = f"gaana:trending:{language.lower()}:{limit}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return [NormalizedSong.model_validate(item) for item in cached]

        client = self._ensure_client()
        raw_trending = await self._call(
            client._safe_request(
                "POST",
                client.api_endpoints.trending_url,
                headers={"Cookie": f"__ul={language};"},
            ),
            context="get_trending",
        )
        if isinstance(raw_trending, dict) and "error" in raw_trending:
            return []

        entities = [
            e for e in (raw_trending.get("entities") or [])[:limit]
            if isinstance(e, dict)
        ] if isinstance(raw_trending, dict) else []
        if not entities:
            return []

        seokeys = [str(e["seokey"]) for e in entities if e.get("seokey")]
        songs: list[NormalizedSong] = []
        if seokeys:
            detailed = await self._call(client.get_track_info(seokeys), context="get_trending_detail")
            if isinstance(detailed, list) and detailed:
                songs = [
                    s for item in detailed
                    if isinstance(item, dict) and "error" not in item and (s := self.normalize_song(item))
                ]

        # If songDetail endpoint rejects requests (e.g., upstream 403), normalize 200 OK trending entities.
        if not songs:
            for entity in entities:
                ns = await self._normalize_trending_fallback_item(client, entity)
                if ns:
                    songs.append(ns)

        if songs:
            await self._cache_set(cache_key, [s.model_dump(mode="json") for s in songs], ttl=300)
        return songs

    async def get_new_releases(self, language: str, limit: int = 20) -> tuple[list[NormalizedSong], list[NormalizedAlbum]]:
        cache_key = f"gaana:newreleases:{language.lower()}:{limit}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            tracks = [NormalizedSong.model_validate(item) for item in cached.get("tracks", [])]
            albums = [NormalizedAlbum.model_validate(item) for item in cached.get("albums", [])]
            return tracks, albums

        client = self._ensure_client()
        raw = await self._call(client.get_new_releases(language, limit), context="get_new_releases")
        if isinstance(raw, dict) and "error" in raw:
            return [], []
        raw_tracks = raw.get("tracks") if isinstance(raw, dict) else []
        raw_albums = raw.get("albums") if isinstance(raw, dict) else []
        tracks = (
            [s for item in raw_tracks if isinstance(item, dict) and "error" not in item and (s := self.normalize_song(item))]
            if isinstance(raw_tracks, list)
            else []
        )
        albums = (
            [a for item in raw_albums if isinstance(item, dict) and "error" not in item and (a := self.normalize_album(item))]
            if isinstance(raw_albums, list)
            else []
        )
        await self._cache_set(
            cache_key,
            {
                "tracks": [t.model_dump(mode="json") for t in tracks],
                "albums": [a.model_dump(mode="json") for a in albums],
            },
            ttl=300,
        )
        return tracks, albums
