import pytest
from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.history import SearchHistory
from app.models.song import Song


@pytest.mark.asyncio
async def test_music_search_persists_songs_and_user_search_history(
    client: AsyncClient, mock_firebase, db_session: AsyncSession
):
    mock_firebase.register_token("tok_m1", uid="fb-m1", email="m1@example.com")
    headers = {"Authorization": "Bearer tok_m1"}

    r = await client.get("/api/v1/music/search?q=arijit&type=all&page=1&page_size=10", headers=headers)
    assert r.status_code == 200
    body = r.json()
    assert len(body["songs"]) == 2
    assert body["songs"][0]["id"] is not None
    assert len(body["albums"]) == 1
    assert len(body["artists"]) == 1

    # Re-search same query does NOT duplicate song metadata
    r2 = await client.get("/api/v1/music/search?q=arijit&type=songs", headers=headers)
    assert r2.status_code == 200
    songs_rows = (await db_session.execute(select(Song))).scalars().all()
    assert len(songs_rows) == 2

    search_rows = (await db_session.execute(select(SearchHistory))).scalars().all()
    assert len(search_rows) == 2


@pytest.mark.asyncio
async def test_music_detail_and_discovery_endpoints(client: AsyncClient):
    s = await client.get("/api/v1/music/songs/kesariya-brahmastra")
    assert s.status_code == 200
    assert s.json()["title"] == "Kesariya"
    song_uuid = s.json()["id"]

    # Retrieve by internal UUID as well
    s_uuid = await client.get(f"/api/v1/music/songs/{song_uuid}")
    assert s_uuid.status_code == 200
    assert s_uuid.json()["provider_song_id"] == "kesariya-brahmastra"

    al = await client.get("/api/v1/music/albums/brahmastra")
    assert al.status_code == 200
    assert len(al.json()["tracks"]) == 1

    ar = await client.get("/api/v1/music/artists/arijit-singh?page=1&page_size=10")
    assert ar.status_code == 200
    assert ar.json()["name"] == "Arijit Singh"

    pl = await client.get("/api/v1/music/playlists/hindi-top-50")
    assert pl.status_code == 200
    assert pl.json()["track_count"] == 2

    tr = await client.get("/api/v1/music/trending?language=Hindi&page=1&page_size=10")
    assert tr.status_code == 200
    assert len(tr.json()) == 2

    nr = await client.get("/api/v1/music/new-releases?language=Hindi")
    assert nr.status_code == 200
    assert len(nr.json()["tracks"]) == 2
    assert len(nr.json()["albums"]) == 1


@pytest.mark.asyncio
async def test_provider_errors_and_timeouts_never_leak_internals(client: AsyncClient, fake_gaanapy):
    fake_gaanapy.should_fail = True
    r_err = await client.get("/api/v1/music/trending?language=Hindi")
    assert r_err.status_code == 502
    assert r_err.json()["error"]["code"] == "music_provider_error"

    fake_gaanapy.should_fail = False
    fake_gaanapy.should_timeout = True
    r_to = await client.get("/api/v1/music/trending?language=Hindi")
    assert r_to.status_code == 504
    assert r_to.json()["error"]["code"] == "music_provider_timeout"
