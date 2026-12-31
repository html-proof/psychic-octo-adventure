import asyncio
import logging
import re
import socket
import sys
import time
from pathlib import Path
from typing import Any
from urllib.parse import quote_plus

import aiohttp

from app.core.cache import CacheBackend
from app.core.exceptions import NotFoundError, UpstreamProviderError, UpstreamTimeoutError
from app.integrations.search_ranking import (
    DEFAULT_INDIAN_LANGUAGES,
    merge_and_rank_candidates,
    normalize_search_text,
)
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
        region: str = "IN",
        default_language: str = "Hindi",
        regional_languages: set[str] | frozenset[str] | None = None,
    ) -> None:
        self.provider = provider
        self.timeout_seconds = timeout_seconds
        self.cache = cache
        self.region = (region or "IN").strip().upper()
        self.default_language = (default_language or "Hindi").strip()
        self.regional_languages = (
            set(regional_languages)
            if regional_languages is not None
            else set(DEFAULT_INDIAN_LANGUAGES)
        )
        self._client: GaanaPy | None = gaanapy_instance
        self._owns_client = gaanapy_instance is None
        self._song_detail_backoff_until: float = 0.0
        self._inflight_autosuggest: dict[str, asyncio.Task[dict[str, Any]]] = {}

    def _with_region(self, url: str) -> str:
        if "country=" in url:
            return url
        sep = "&" if "?" in url else "?"
        return f"{url}{sep}country={self.region}"

    def _region_headers(self, language: str | None = None) -> dict[str, str]:
        lang = (language or self.default_language).strip() or "Hindi"
        return {
            "Accept-Language": "en-IN,hi-IN;q=0.9,en;q=0.8",
            "Cookie": f"country={self.region}; __ul={lang};",
        }

    def _can_try_song_detail(self) -> bool:
        return time.monotonic() >= self._song_detail_backoff_until

    def _note_song_detail_empty(self) -> None:
        self._song_detail_backoff_until = time.monotonic() + 300.0

    async def start(self) -> None:
        if self._client is None:
            self._client = GaanaPy()
            # Prefer IPv4 + standard JSON headers so Windows/Linux hosts don't stall on IPv6 routes.
            old_session = getattr(self._client, "aiohttp", None)
            if old_session is not None and not old_session.closed:
                await old_session.close()
            self._client.aiohttp = aiohttp.ClientSession(
                connector=aiohttp.TCPConnector(family=socket.AF_INET, ttl_dns_cache=300, limit=30),
                timeout=aiohttp.ClientTimeout(total=self.timeout_seconds),
                headers={
                    "Accept": "application/json",
                    "Accept-Language": "en-IN,hi-IN;q=0.9,en;q=0.8",
                    "User-Agent": "Mozilla/5.0",
                    "Origin": "https://gaana.com",
                    "Referer": "https://gaana.com/",
                },
            )
            self._owns_client = True

    async def close(self) -> None:
        for task in list(self._inflight_autosuggest.values()):
            task.cancel()
        self._inflight_autosuggest.clear()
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

    @staticmethod
    def _artwork_from_search_aw(artwork: Any) -> tuple[str | None, ArtworkUrls]:
        if not isinstance(artwork, str) or not artwork.strip():
            return None, ArtworkUrls()
        large = artwork.replace("size_m", "size_l").replace("size_s", "size_l")
        medium = artwork.replace("size_l", "size_m").replace("size_s", "size_m")
        small = artwork.replace("size_l", "size_s").replace("size_m", "size_s")
        return large or medium or artwork, ArtworkUrls(large=large, medium=medium, small=small)

    @staticmethod
    def _clean_artist_csv(artists_raw: Any) -> str | None:
        if not artists_raw:
            return None
        cleaned = ", ".join(a.strip() for a in str(artists_raw).split(",") if a.strip())
        if cleaned.lower() == "artist":
            return None
        return cleaned or None

    async def _normalize_search_fallback_item(self, item: dict[str, Any]) -> NormalizedSong | None:
        seokey = item.get("seo") or item.get("seokey") or item.get("id")
        if not seokey:
            return None
        primary_art, artwork_urls = self._artwork_from_search_aw(item.get("aw") or item.get("artwork"))
        tags = item.get("tags")
        genre = ", ".join(str(t) for t in tags[:3]) if isinstance(tags, list) and tags else (item.get("cat") or None)
        lang_val = item.get("language")
        if not lang_val and isinstance(item.get("lang"), list) and item["lang"]:
            lang_val = item["lang"][0]
        artist_name = self._clean_artist_csv(item.get("sti"))
        return NormalizedSong(
            provider=self.provider,
            provider_song_id=str(seokey),
            track_id=str(item.get("id") or item.get("iid") or "") or None,
            title=str(item.get("ti") or item.get("name") or seokey),
            artist_name=artist_name,
            language=str(lang_val) if lang_val else None,
            genre=str(genre) if genre else None,
            is_explicit=bool(item.get("pw") == 1),
            artwork_url=primary_art,
            artwork=artwork_urls,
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

    def _normalize_search_album_item(self, item: dict[str, Any]) -> NormalizedAlbum | None:
        seokey = item.get("seo") or item.get("seokey") or item.get("id")
        if not seokey:
            return None
        primary_art, artwork_urls = self._artwork_from_search_aw(item.get("aw") or item.get("artwork"))
        lang_val = item.get("language")
        if not lang_val and isinstance(item.get("lang"), list) and item["lang"]:
            lang_val = item["lang"][0]
        return NormalizedAlbum(
            provider=self.provider,
            provider_album_id=str(seokey),
            album_id=str(item.get("id") or item.get("iid") or "") or None,
            title=str(item.get("ti") or item.get("title") or seokey),
            artist_name=self._clean_artist_csv(item.get("sti")),
            language=str(lang_val) if lang_val else None,
            artwork_url=primary_art,
            artwork=artwork_urls,
            album_url=f"https://gaana.com/album/{seokey}",
        )

    def _normalize_search_artist_item(self, item: dict[str, Any]) -> NormalizedArtist | None:
        seokey = item.get("seo") or item.get("seokey") or item.get("id")
        if not seokey:
            return None
        primary_art, artwork_urls = self._artwork_from_search_aw(item.get("aw") or item.get("artwork"))
        return NormalizedArtist(
            provider=self.provider,
            provider_artist_id=str(seokey),
            artist_id=str(item.get("id") or item.get("iid") or "") or None,
            name=str(item.get("ti") or item.get("name") or seokey),
            artwork_url=primary_art,
            artwork=artwork_urls,
            artist_url=f"https://gaana.com/artist/{seokey}",
        )

    async def _fetch_autosuggest(self, query: str) -> dict[str, Any]:
        norm_q = normalize_search_text(query) or query.strip().lower()
        cache_key = f"gaana:autosuggest:v3:{self.region.lower()}:{norm_q}"
        cached = await self._cache_get(cache_key)
        if isinstance(cached, dict):
            return cached

        existing_task = self._inflight_autosuggest.get(norm_q)
        if existing_task is None or existing_task.done():
            async def _load() -> dict[str, Any]:
                client = self._ensure_client()
                encoded_query = quote_plus(query)
                url = f"https://gaana.com/apiv2?country={self.region}&type=search&autocomplete=1&keyword={encoded_query}"
                try:
                    raw = await self._call(
                        client._safe_request("POST", url, headers=self._region_headers()),
                        context="search_autosuggest",
                    )
                    if isinstance(raw, dict) and "error" not in raw:
                        await self._cache_set(cache_key, raw, ttl=300)
                        return raw
                except Exception:
                    return {}
                return {}

            task = asyncio.create_task(_load())
            self._inflight_autosuggest[norm_q] = task
            task.add_done_callback(lambda _t, k=norm_q: self._inflight_autosuggest.pop(k, None))
            existing_task = task

        try:
            return await asyncio.shield(existing_task)
        except Exception:
            return {}

    async def _search_raw_entity(
        self,
        *,
        query: str,
        url_prefix: str,
        context: str,
    ) -> tuple[list[dict[str, Any]], dict[str, Any], bool]:
        client = self._ensure_client()
        encoded_query = quote_plus(query)
        target_url = self._with_region(url_prefix + encoded_query)
        raw_search, autosuggest = await asyncio.gather(
            self._call(
                client._safe_request("POST", target_url, headers=self._region_headers()),
                context=context,
            ),
            self._fetch_autosuggest(query),
        )
        had_error = not isinstance(raw_search, dict) or "error" in raw_search
        gd: list[dict[str, Any]] = []
        if not had_error:
            raw_gr = raw_search.get("gr")
            if isinstance(raw_gr, list) and raw_gr and isinstance(raw_gr[0], dict):
                raw_gd = raw_gr[0].get("gd") or []
                gd = [item for item in raw_gd if isinstance(item, dict)]
        return gd, autosuggest if isinstance(autosuggest, dict) else {}, had_error

    async def search_songs(self, query: str, limit: int = 20) -> list[NormalizedSong]:
        norm_q = normalize_search_text(query) or query.strip().lower()
        cache_key = f"gaana:search:songs:v4:{self.region.lower()}:{norm_q}:{limit}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return [NormalizedSong.model_validate(item) for item in cached]

        client = self._ensure_client()
        gd, autosuggest, had_error = await self._search_raw_entity(
            query=query,
            url_prefix=client.api_endpoints.search_songs_url,
            context="search_songs",
        )
        ranked = merge_and_rank_candidates(
            query,
            primary_items=gd,
            autosuggest_groups=autosuggest.get("gr") if isinstance(autosuggest, dict) else None,
            entity_type="track",
            corrected_query=autosuggest.get("q") if isinstance(autosuggest, dict) else None,
            limit=limit,
            regional_languages=self.regional_languages,
        )
        songs: list[NormalizedSong] = []
        for item in ranked:
            ns = await self._normalize_search_fallback_item(item)
            if ns:
                songs.append(ns)
        if songs or not had_error:
            await self._cache_set(cache_key, [s.model_dump(mode="json") for s in songs], ttl=300 if songs else 120)
        return songs

    async def search_albums(self, query: str, limit: int = 20) -> list[NormalizedAlbum]:
        norm_q = normalize_search_text(query) or query.strip().lower()
        cache_key = f"gaana:search:albums:v4:{self.region.lower()}:{norm_q}:{limit}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return [NormalizedAlbum.model_validate(item) for item in cached]

        client = self._ensure_client()
        gd, autosuggest, had_error = await self._search_raw_entity(
            query=query,
            url_prefix=client.api_endpoints.search_albums_url,
            context="search_albums",
        )
        ranked = merge_and_rank_candidates(
            query,
            primary_items=gd,
            autosuggest_groups=autosuggest.get("gr") if isinstance(autosuggest, dict) else None,
            entity_type="album",
            corrected_query=autosuggest.get("q") if isinstance(autosuggest, dict) else None,
            limit=limit,
            regional_languages=self.regional_languages,
        )
        albums = [a for item in ranked if (a := self._normalize_search_album_item(item)) is not None]
        if albums or not had_error:
            await self._cache_set(cache_key, [a.model_dump(mode="json") for a in albums], ttl=300 if albums else 120)
        return albums

    async def search_artists(self, query: str, limit: int = 20) -> list[NormalizedArtist]:
        norm_q = normalize_search_text(query) or query.strip().lower()
        cache_key = f"gaana:search:artists:v4:{self.region.lower()}:{norm_q}:{limit}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return [NormalizedArtist.model_validate(item) for item in cached]

        client = self._ensure_client()
        gd, autosuggest, had_error = await self._search_raw_entity(
            query=query,
            url_prefix=client.api_endpoints.search_artists_url,
            context="search_artists",
        )
        ranked = merge_and_rank_candidates(
            query,
            primary_items=gd,
            autosuggest_groups=autosuggest.get("gr") if isinstance(autosuggest, dict) else None,
            entity_type="artist",
            corrected_query=autosuggest.get("q") if isinstance(autosuggest, dict) else None,
            limit=limit,
            regional_languages=self.regional_languages,
        )
        artists = [a for item in ranked if (a := self._normalize_search_artist_item(item)) is not None]
        if artists or not had_error:
            await self._cache_set(cache_key, [a.model_dump(mode="json") for a in artists], ttl=300 if artists else 120)
        return artists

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

    async def _format_raw_track_list(self, client: GaanaPy, raw_tracks: Any) -> list[NormalizedSong]:
        if not isinstance(raw_tracks, list):
            return []
        formatted = await asyncio.gather(
            *[
                client.format_json_songs(t)
                for t in raw_tracks
                if isinstance(t, dict) and t.get("seokey")
            ],
            return_exceptions=True,
        )
        songs: list[NormalizedSong] = []
        for item in formatted:
            if isinstance(item, dict) and "error" not in item:
                ns = self.normalize_song(item)
                if ns is not None:
                    songs.append(ns)
        return songs

    @staticmethod
    def _extract_trending_album_seokey(entity: dict[str, Any]) -> str | None:
        ei = entity.get("entity_info")
        if not isinstance(ei, list):
            return None
        for info in ei:
            if isinstance(info, dict) and info.get("key") == "album":
                val = info.get("value")
                if isinstance(val, list) and val and isinstance(val[0], dict):
                    seo = val[0].get("album_seokey") or val[0].get("seokey")
                    if seo:
                        return str(seo)
        return None

    async def get_song(self, seokey: str) -> NormalizedSong:
        cache_key = f"gaana:song:{seokey}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return NormalizedSong.model_validate(cached)

        client = self._ensure_client()
        if not self._can_try_song_detail():
            raise NotFoundError("Song not found.")
        try:
            raw = await self._call(client.get_track_info([seokey]), context="get_song")
        except (UpstreamProviderError, UpstreamTimeoutError):
            self._note_song_detail_empty()
            raise NotFoundError("Song not found.")
        if isinstance(raw, dict) and "error" in raw:
            self._note_song_detail_empty()
            raise NotFoundError("Song not found.")
        if not raw or not isinstance(raw, list):
            self._note_song_detail_empty()
            raise NotFoundError("Song not found.")
        song = self.normalize_song(raw[0])
        if song is None:
            raise NotFoundError("Song not found.")
        await self._cache_set(cache_key, song.model_dump(mode="json"), ttl=180)
        return song

    @staticmethod
    def _clean_song_title(title: str | None) -> str:
        if not title:
            return ""
        cleaned = re.sub(r"\s*\(From\s+\"[^\"]+\"\)\s*", " ", title, flags=re.IGNORECASE)
        cleaned = re.sub(r"\s*\([^)]*\)\s*", " ", cleaned)
        return re.sub(r"\s+", " ", cleaned).strip()

    @staticmethod
    def _extract_from_album_hint(title: str | None) -> str | None:
        if not title:
            return None
        match = re.search(r'\(From\s+"([^"]+)"\)', title, flags=re.IGNORECASE)
        if match and match.group(1).strip():
            return match.group(1).strip()
        return None

    @classmethod
    def _match_track_in_album(
        cls,
        album: NormalizedAlbum,
        seokey: str,
        track_id: str | None,
        title: str | None,
    ) -> NormalizedSong | None:
        norm_title = cls._clean_song_title(title).lower()
        for track in album.tracks:
            if track.provider_song_id == seokey or (track_id and track.track_id == track_id):
                return track
        for track in album.tracks:
            if track.provider_song_id.startswith(seokey + "-") or seokey.startswith(track.provider_song_id + "-"):
                return track
        if norm_title:
            for track in album.tracks:
                if cls._clean_song_title(track.title).lower() == norm_title:
                    return track
        return None

    async def _search_album_seokeys(self, client: GaanaPy, query: str, limit: int = 5) -> list[str]:
        if not query or not query.strip():
            return []
        raw = await self._call(
            client._safe_request("POST", client.api_endpoints.search_albums_url + quote_plus(query.strip())),
            context="search_album_candidates",
        )
        if not isinstance(raw, dict) or "error" in raw:
            return []
        gd = (raw.get("gr") or [{}])[0].get("gd", [])
        return [
            str(item["seo"])
            for item in gd[:limit]
            if isinstance(item, dict) and item.get("seo")
        ]

    async def resolve_song_by_metadata(
        self,
        seokey: str,
        *,
        album_seokey: str | None = None,
        title: str | None = None,
        artist_name: str | None = None,
        track_id: str | None = None,
    ) -> NormalizedSong | None:
        cache_key = f"gaana:song:{seokey}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            cached_song = NormalizedSong.model_validate(cached)
            if cached_song.stream_urls.medium_quality or cached_song.stream_urls.high_quality:
                return cached_song

        if album_seokey:
            matched = await self.get_song_from_album(seokey, album_seokey)
            if matched is not None:
                return matched

        client = self._ensure_client()
        queries: list[str] = []
        hint_album = self._extract_from_album_hint(title)
        if hint_album:
            queries.append(hint_album)
        clean_title = self._clean_song_title(title)
        if clean_title:
            queries.append(clean_title)
        if not queries and seokey:
            queries.append(seokey.replace("-", " "))
        queries = list(dict.fromkeys(queries))[:2]

        candidate_albums: list[str] = []
        for q in queries:
            for alb in await self._search_album_seokeys(client, q, limit=5):
                if alb not in candidate_albums:
                    candidate_albums.append(alb)

        sem = asyncio.Semaphore(4)

        async def check_album(alb_seo: str) -> NormalizedSong | None:
            async with sem:
                try:
                    album = await self.get_album(alb_seo)
                    return self._match_track_in_album(album, seokey, track_id, title)
                except Exception:
                    return None

        if candidate_albums:
            results = await asyncio.gather(*[check_album(a) for a in candidate_albums[:6]])
            for matched in results:
                if matched is not None and (
                    matched.stream_urls.medium_quality or matched.stream_urls.high_quality
                ):
                    await self._cache_set(cache_key, matched.model_dump(mode="json"), ttl=180)
                    return matched

        # Fallback: check artist top tracks if artist name is known
        if artist_name:
            first_artist = artist_name.split(",")[0].strip()
            if first_artist:
                raw_ar = await self._call(
                    client._safe_request("POST", client.api_endpoints.search_artists_url + quote_plus(first_artist)),
                    context="resolve_song_artist_search",
                )
                ar_gd = (raw_ar.get("gr") or [{}])[0].get("gd", []) if isinstance(raw_ar, dict) else []
                if ar_gd and isinstance(ar_gd[0], dict) and ar_gd[0].get("id"):
                    raw_tracks = await self._call(
                        client._safe_request("POST", client.api_endpoints.artist_top_tracks + str(ar_gd[0]["id"])),
                        context="resolve_song_artist_tracks",
                    )
                    entities = raw_tracks.get("entities") if isinstance(raw_tracks, dict) else []
                    for ent in (entities or [])[:30]:
                        if isinstance(ent, dict) and (
                            ent.get("seokey") == seokey or (track_id and str(ent.get("entity_id")) == track_id)
                        ):
                            alb_seo = self._extract_trending_album_seokey(ent)
                            if alb_seo:
                                matched = await self.get_song_from_album(seokey, alb_seo)
                                if matched is not None:
                                    return matched
        return None

    async def get_song_from_album(self, seokey: str, album_seokey: str) -> NormalizedSong | None:
        if not seokey or not album_seokey:
            return None
        cache_key = f"gaana:song:{seokey}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return NormalizedSong.model_validate(cached)

        try:
            album = await self.get_album(album_seokey)
        except (NotFoundError, UpstreamProviderError, UpstreamTimeoutError):
            return None

        matched = self._match_track_in_album(album, seokey, None, None)
        if matched is not None:
            await self._cache_set(cache_key, matched.model_dump(mode="json"), ttl=180)
            return matched
        return None

    async def get_album(self, seokey: str) -> NormalizedAlbum:
        cache_key = f"gaana:album:{seokey}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return NormalizedAlbum.model_validate(cached)

        client = self._ensure_client()
        # Call albumDetail once directly so embedded tracks (with stream URLs) are preserved
        # without redundant songDetail requests.
        raw_detail = await self._call(
            client._safe_request("POST", self._with_region(client.api_endpoints.album_details_url + seokey)),
            context="get_album",
        )
        if isinstance(raw_detail, dict) and "error" not in raw_detail and raw_detail.get("album"):
            formatted_album = await client.format_json_albums(raw_detail, info=False)
            if isinstance(formatted_album, dict) and "error" not in formatted_album:
                album = self.normalize_album(formatted_album)
                if album is not None:
                    tracks = await self._format_raw_track_list(client, raw_detail.get("tracks"))
                    album = album.model_copy(update={"tracks": tracks})
                    await self._cache_set(cache_key, album.model_dump(mode="json"), ttl=300)
                    return album

        raw = await self._call(client.get_album_info([seokey], True), context="get_album_fallback")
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
        raw_detail = await self._call(
            client._safe_request("POST", self._with_region(client.api_endpoints.artist_details_url + seokey)),
            context="get_artist",
        )
        artist_list = raw_detail.get("artist") if isinstance(raw_detail, dict) else None
        if not artist_list or not isinstance(artist_list, list):
            raise NotFoundError("Artist not found.")
        formatted_artist = await client.format_json_artists(raw_detail, limit, page, info=False)
        if isinstance(formatted_artist, dict) and "error" in formatted_artist:
            raise NotFoundError("Artist not found.")
        artist = self.normalize_artist(formatted_artist)
        if artist is None:
            raise NotFoundError("Artist not found.")

        top_tracks: list[NormalizedSong] = []
        total_tracks: int | None = None
        if artist.artist_id:
            raw_list = await self._call(
                client._safe_request("POST", self._with_region(client.api_endpoints.artist_top_tracks + artist.artist_id)),
                context="get_artist_tracks",
            )
            entities = raw_list.get("entities") if isinstance(raw_list, dict) else []
            if isinstance(entities, list) and entities:
                total_tracks = len(entities)
                offset = (page - 1) * limit
                page_entities = [e for e in entities[offset : offset + limit] if isinstance(e, dict)]
                top_tracks = await self._resolve_entities_via_albums(client, page_entities)

        artist = artist.model_copy(update={"top_tracks": top_tracks, "total_tracks": total_tracks or len(top_tracks)})
        await self._cache_set(cache_key, artist.model_dump(mode="json"), ttl=300)
        return artist

    async def _resolve_entities_via_albums(self, client: GaanaPy, entities: list[dict[str, Any]]) -> list[NormalizedSong]:
        unique_albums = list(dict.fromkeys(
            seo for e in entities if (seo := self._extract_trending_album_seokey(e))
        ))
        sem = asyncio.Semaphore(6)
        album_tracks_by_seokey: dict[str, NormalizedSong] = {}

        async def fetch_album_tracks(album_seo: str) -> None:
            async with sem:
                try:
                    album = await self.get_album(album_seo)
                    for tr in album.tracks:
                        album_tracks_by_seokey[tr.provider_song_id] = tr
                except Exception:
                    pass

        if unique_albums:
            await asyncio.gather(*[fetch_album_tracks(a) for a in unique_albums])

        songs: list[NormalizedSong] = []
        for entity in entities:
            seo = str(entity.get("seokey") or "")
            matched = album_tracks_by_seokey.get(seo)
            if matched is not None:
                songs.append(matched)
            else:
                ns = await self._normalize_trending_fallback_item(client, entity)
                if ns:
                    songs.append(ns)
        return songs

    async def get_playlist(self, seokey: str) -> NormalizedPlaylist:
        cache_key = f"gaana:playlist:{seokey}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return NormalizedPlaylist.model_validate(cached)

        client = self._ensure_client()
        tracks: list[NormalizedSong] = []
        raw_detail = await self._call(
            client._safe_request("POST", self._with_region(client.api_endpoints.playlist_details_url + seokey)),
            context="get_playlist",
        )
        if isinstance(raw_detail, dict) and "error" not in raw_detail and raw_detail.get("tracks"):
            tracks = await self._format_raw_track_list(client, raw_detail.get("tracks"))

        if not tracks:
            raw = await self._call(client.get_playlist_info(seokey), context="get_playlist_fallback")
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
        cache_key = f"gaana:trending:{self.region.lower()}:{language.lower()}:{limit}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            return [NormalizedSong.model_validate(item) for item in cached]

        client = self._ensure_client()
        raw_trending = await self._call(
            client._safe_request(
                "POST",
                self._with_region(client.api_endpoints.trending_url),
                headers=self._region_headers(language),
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

        has_album_hints = any(self._extract_trending_album_seokey(e) for e in entities)
        seokeys = [str(e["seokey"]) for e in entities if e.get("seokey")]
        songs: list[NormalizedSong] = []
        if seokeys and not has_album_hints and self._can_try_song_detail():
            try:
                detailed = await self._call(client.get_track_info(seokeys), context="get_trending_detail")
                if isinstance(detailed, list) and detailed:
                    songs = [
                        s for item in detailed
                        if isinstance(item, dict) and "error" not in item and (s := self.normalize_song(item))
                    ]
            except (NotFoundError, UpstreamProviderError, UpstreamTimeoutError):
                songs = []
            if not songs:
                self._note_song_detail_empty()

        # Resolve full tracks (with stream URLs) via albumDetail, then fall back to summary items.
        if not songs:
            songs = await self._resolve_entities_via_albums(client, entities)

        if songs:
            await self._cache_set(cache_key, [s.model_dump(mode="json") for s in songs], ttl=300)
        return songs

    async def get_new_releases(self, language: str, limit: int = 20) -> tuple[list[NormalizedSong], list[NormalizedAlbum]]:
        cache_key = f"gaana:newreleases:{self.region.lower()}:{language.lower()}:{limit}"
        cached = await self._cache_get(cache_key)
        if cached is not None:
            tracks = [NormalizedSong.model_validate(item) for item in cached.get("tracks", [])]
            albums = [NormalizedAlbum.model_validate(item) for item in cached.get("albums", [])]
            return tracks, albums

        client = self._ensure_client()
        raw_nr = await self._call(
            client._safe_request(
                "POST",
                self._with_region(client.api_endpoints.new_releases_url + language),
                headers=self._region_headers(language),
            ),
            context="get_new_releases",
        )
        if not isinstance(raw_nr, dict) or "error" in raw_nr:
            return [], []

        entities = [e for e in (raw_nr.get("entities") or [])[:limit] if isinstance(e, dict)]
        tr_entities = [e for e in entities if e.get("entity_type") == "TR" and e.get("seokey")]
        al_seokeys = [str(e["seokey"]) for e in entities if e.get("entity_type") == "AL" and e.get("seokey")]

        tracks: list[NormalizedSong] = []
        if tr_entities:
            tracks = await self._resolve_entities_via_albums(client, tr_entities)

        albums: list[NormalizedAlbum] = []
        if al_seokeys:
            raw_albums = await self._call(client.get_album_info(al_seokeys, False), context="get_new_releases_albums")
            if isinstance(raw_albums, list):
                albums = [
                    a for item in raw_albums
                    if isinstance(item, dict) and "error" not in item and (a := self.normalize_album(item))
                ]

        await self._cache_set(
            cache_key,
            {
                "tracks": [t.model_dump(mode="json") for t in tracks],
                "albums": [a.model_dump(mode="json") for a in albums],
            },
            ttl=300,
        )
        return tracks, albums
