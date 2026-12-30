import pytest
from httpx import AsyncClient


@pytest.mark.asyncio
async def test_history_endpoints_and_user_isolation(client: AsyncClient, mock_firebase):
    mock_firebase.register_token("tok_h1", uid="fb-h-1", email="h1@example.com")
    mock_firebase.register_token("tok_h2", uid="fb-h-2", email="h2@example.com")
    h1 = {"Authorization": "Bearer tok_h1"}
    h2 = {"Authorization": "Bearer tok_h2"}

    # User 1 searches & plays Song X twice, Song Y once
    await client.get("/api/v1/music/search?q=arijit&type=songs", headers=h1)
    await client.post(
        "/api/v1/playback/start",
        headers=h1,
        json={"provider_song_id": "song-x", "title": "Song X", "duration_seconds": 150, "idempotency_key": "hx-1"},
    )
    s2 = await client.post(
        "/api/v1/playback/start",
        headers=h1,
        json={"provider_song_id": "song-x", "title": "Song X", "duration_seconds": 150, "idempotency_key": "hx-2"},
    )
    hist_x2_id = s2.json()["history_id"]
    await client.post(
        "/api/v1/playback/start",
        headers=h1,
        json={"provider_song_id": "song-y", "title": "Song Y", "duration_seconds": 150, "idempotency_key": "hy-1"},
    )

    # Search history
    sh = await client.get("/api/v1/history/search", headers=h1)
    assert sh.status_code == 200
    assert sh.json()["pagination"]["total"] == 1

    # Listening history & recently played & most played
    lh = await client.get("/api/v1/history/listening", headers=h1)
    assert lh.json()["pagination"]["total"] == 3

    rp = await client.get("/api/v1/history/recently-played", headers=h1)
    assert rp.json()["pagination"]["total"] == 2

    mp = await client.get("/api/v1/history/most-played", headers=h1)
    assert mp.json()["items"][0]["song"]["provider_song_id"] == "song-x"
    assert mp.json()["items"][0]["play_count"] == 2

    # User 2 cannot see or delete User 1's history
    assert (await client.get("/api/v1/history/search", headers=h2)).json()["pagination"]["total"] == 0
    assert (await client.delete(f"/api/v1/history/{hist_x2_id}", headers=h2)).status_code == 404

    # User 1 deletes single history item, then clears remaining
    assert (await client.delete(f"/api/v1/history/{hist_x2_id}", headers=h1)).status_code == 200
    assert (await client.delete("/api/v1/history/search", headers=h1)).json()["deleted_count"] == 1
    assert (await client.delete("/api/v1/history/listening", headers=h1)).json()["deleted_count"] == 2
