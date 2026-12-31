import sys
from pathlib import Path
from unittest.mock import AsyncMock

import pytest

BACKEND_DIR = Path(__file__).resolve().parents[1]
REPO_ROOT = BACKEND_DIR.parent
for path_str in (str(REPO_ROOT), str(BACKEND_DIR)):
    if path_str not in sys.path:
        sys.path.insert(0, path_str)

from app.core.cache import CacheBackend
from app.integrations.gaanapy_client import GaanaPyClient
from app.integrations.search_ranking import merge_and_rank_candidates, normalize_search_text


def test_ranks_exact_hit_above_unrelated_collaborative_filter_and_covers():
    primary_tracks = [
        {
            "id": 944286,
            "ti": "Tum Hi Ho",
            "sti": "Mithoon,Arijit Singh",
            "seo": "tumhiho",
            "scoreF": 1657973.1,
            "boostValue": 143.6,
            "hf": 1,
            "language": "Hindi",
        },
        {
            "id": 500001,
            "ti": 'Bandhu 2.0 (From "Cocktail 2")',
            "sti": "Pritam,Kavita Seth,Neeraj Sridhar",
            "seo": "bandhu-20-from-cocktail-2",
            "scoreF": 174134.16,
            "boostValue": 127.6,
            "language": "Hindi",
        },
        {
            "id": 500002,
            "ti": "Tum Hi Ho Bandhu",
            "sti": "Kavita Seth,Pritam,Neeraj Sridhar",
            "seo": "tum-hi-ho-bandhu-9",
            "scoreF": 3676.6,
            "boostValue": 115.7,
            "language": "Hindi",
        },
        {
            "id": 500003,
            "ti": "Tum Hi Ho (Instrumental)",
            "sti": "Mithoon",
            "seo": "tum-hi-ho-instrumental",
            "scoreF": 209214.25,
            "boostValue": 49.2,
            "language": "Hindi",
        },
    ]

    ranked = merge_and_rank_candidates(
        "tum hi ho",
        primary_items=primary_tracks,
        autosuggest_groups=None,
        entity_type="track",
        limit=10,
    )
    seos = [item["seo"] for item in ranked]
    assert seos[0] == "tumhiho"
    assert seos.index("tum-hi-ho-bandhu-9") < seos.index("tum-hi-ho-instrumental")
    assert seos[-1] == "bandhu-20-from-cocktail-2"


def test_artist_query_demotes_mashups_and_surfaces_canonical_artist_and_tracks():
    songs = [
        {
            "id": 1,
            "ti": "Arijit Singh Mashup (By DJ Paroma)",
            "sti": "Jeet Gannguli,Arijit Singh",
            "seo": "arijit-mashup",
            "scoreF": 900000.0,
            "boostValue": 110.0,
        },
        {
            "id": 2,
            "ti": "Heeriye (feat. Arijit Singh)",
            "sti": "Jasleen Royal,Arijit Singh,Dulquer Salmaan",
            "seo": "heeriye-feat-arijit-singh",
            "scoreF": 1500000.0,
            "boostValue": 140.0,
            "hf": 1,
        },
    ]
    ranked_songs = merge_and_rank_candidates(
        "arjit singh",
        primary_items=songs,
        autosuggest_groups=None,
        entity_type="track",
        corrected_query="arijit singh",
        limit=10,
    )
    assert ranked_songs[0]["seo"] == "heeriye-feat-arijit-singh"

    artists = [
        {
            "id": 10,
            "ti": "Arijit Singh RR",
            "sti": "Artist",
            "seo": "arijit-singh-rr",
            "scoreF": 3000.0,
            "boostValue": 14.0,
        },
        {
            "id": 2,
            "ti": "Arijit Singh",
            "sti": "Artist",
            "seo": "arijit-singh",
            "scoreF": 1470638.5,
            "boostValue": 190.3,
            "hf": 1,
        },
    ]
    ranked_artists = merge_and_rank_candidates(
        "arjit singh",
        primary_items=artists,
        autosuggest_groups=None,
        entity_type="artist",
        corrected_query="arijit singh",
        limit=10,
    )
    assert ranked_artists[0]["seo"] == "arijit-singh"


def test_album_ranking_penalizes_unrelated_compilations_and_surfaces_autosuggest():
    primary_albums = [
        {
            "id": 16362123,
            "ti": "World Music Day - Best Of Bollywood Hits",
            "sti": "Kanika Kapoor,Darshan Raval",
            "seo": "world-music-day-best-of-bollywood-hits",
            "scoreF": 954431.6,
            "boostValue": 135.1,
        },
        {
            "id": 151217,
            "ti": "Arijit Singh - Tum Hi Ho",
            "sti": "Nandini Srikar,Arijit Singh",
            "seo": "arijit-singh-tum-hi-ho",
            "scoreF": 3881.1,
            "boostValue": 102.4,
        },
    ]
    autosuggest_groups = [
        {
            "ty": "Album",
            "gd": [
                {
                    "id": 99999,
                    "ty": "Album",
                    "ti": "Aashiqui 2",
                    "sti": "Mithoon,Arijit Singh",
                    "seo": "aashiqui-2",
                    "scoreF": 456078.4,
                    "boostValue": 144.2,
                }
            ],
        }
    ]
    ranked = merge_and_rank_candidates(
        "tum hi ho",
        primary_items=primary_albums,
        autosuggest_groups=autosuggest_groups,
        entity_type="album",
        limit=10,
    )
    seos = [a["seo"] for a in ranked]
    assert seos[0] == "arijit-singh-tum-hi-ho"
    assert seos.index("aashiqui-2") < seos.index("world-music-day-best-of-bollywood-hits")


def test_diacritic_and_compact_normalization():
    assert normalize_search_text("Brahmāstra: Part One!") == "brahmastra part one"
    assert normalize_search_text("Arijit's Hits") == "arijits hits"


@pytest.mark.asyncio
async def test_gaanapy_client_search_shares_singleflight_autosuggest_and_skips_n_plus_one_details():
    import asyncio

    cache = CacheBackend()

    class StubRawGaanaPy:
        class api_endpoints:
            search_songs_url = "https://mock/search?secType=track&keyword="
            search_albums_url = "https://mock/search?secType=album&keyword="
            search_artists_url = "https://mock/search?secType=artist&keyword="

        def __init__(self) -> None:
            self.calls: list[str] = []

        async def _safe_request(self, method: str, url: str, **kwargs):
            self.calls.append(url)
            if "autocomplete=1" in url:
                await asyncio.sleep(0.02)
                return {
                    "q": "tum hi ho",
                    "gr": [
                        {
                            "ty": "Mix",
                            "gd": [
                                {
                                    "id": 944286,
                                    "ty": "Track",
                                    "ti": "Tum Hi Ho",
                                    "sti": "Mithoon, Arijit Singh",
                                    "seo": "tumhiho",
                                    "aw": "https://cdn.example/size_m.jpg",
                                    "scoreF": 2000000,
                                    "boostValue": 144,
                                    "hf": 1,
                                    "language": "Hindi",
                                }
                            ],
                        }
                    ],
                }
            if "secType=track" in url:
                return {"gr": [{"ty": "Track", "gd": []}]}
            if "secType=album" in url:
                return {
                    "gr": [
                        {
                            "ty": "Album",
                            "gd": [
                                {
                                    "id": 151217,
                                    "ti": "Arijit Singh - Tum Hi Ho",
                                    "sti": "Arijit Singh",
                                    "seo": "arijit-singh-tum-hi-ho",
                                    "aw": "https://cdn.example/a_size_m.jpg",
                                    "boostValue": 102,
                                }
                            ],
                        }
                    ]
                }
            if "secType=artist" in url:
                return {"gr": []}
            return {}

        get_track_info = AsyncMock(side_effect=AssertionError("Must not call get_track_info during search"))
        search_albums = AsyncMock(side_effect=AssertionError("Must not call detail fanout search_albums"))
        search_artists = AsyncMock(side_effect=AssertionError("Must not call detail fanout search_artists"))

    stub = StubRawGaanaPy()
    client = GaanaPyClient(cache=cache, gaanapy_instance=stub)  # type: ignore[arg-type]

    songs, albums, artists = await asyncio.gather(
        client.search_songs("tum hi ho", limit=20),
        client.search_albums("tum hi ho", limit=20),
        client.search_artists("tum hi ho", limit=20),
    )

    assert len(songs) == 1
    assert songs[0].title == "Tum Hi Ho"
    assert songs[0].artwork_url == "https://cdn.example/size_l.jpg"
    assert len(albums) == 1
    assert albums[0].title == "Arijit Singh - Tum Hi Ho"
    assert artists == []

    # Concurrent search_songs + search_albums + search_artists should issue exactly 4 HTTP calls total:
    # 1 track + 1 album + 1 artist + 1 shared single-flight autocomplete=1 call.
    assert len(stub.calls) == 4
    assert sum(1 for u in stub.calls if "autocomplete=1" in u) == 1

    # Second identical search (including empty artists) must be served 100% from cache with 0 new calls.
    calls_before = len(stub.calls)
    songs2, albums2, artists2 = await asyncio.gather(
        client.search_songs("Tum Hi Ho", limit=20),
        client.search_albums("tum  hi ho", limit=20),
        client.search_artists("tum hi ho", limit=20),
    )
    assert len(stub.calls) == calls_before
    assert len(songs2) == 1
    assert len(albums2) == 1
    assert artists2 == []
