import pytest
from httpx import AsyncClient


@pytest.mark.asyncio
async def test_library_songs_albums_artists_playlists_and_ownership(client: AsyncClient, mock_firebase):
    mock_firebase.register_token("tok_l1", uid="fb-l1", email="l1@example.com")
    mock_firebase.register_token("tok_l2", uid="fb-l2", email="l2@example.com")
    h1 = {"Authorization": "Bearer tok_l1"}
    h2 = {"Authorization": "Bearer tok_l2"}

    # Save song (favorite)
    ss = await client.post(
        "/api/v1/library/songs",
        headers=h1,
        json={
            "provider_song_id": "fav-track-1",
            "title": "Fav Track",
            "artist_name": "Shreya Ghoshal",
            "language": "Hindi",
            "is_favorite": True,
        },
    )
    assert ss.status_code == 201
    song_id = ss.json()["song_id"]

    # Save album, artist, provider playlist
    al = await client.post(
        "/api/v1/library/albums",
        headers=h1,
        json={"provider_album_id": "alb-1", "title": "Album One", "artist_name": "Arijit"},
    )
    assert al.status_code == 201

    ar = await client.post(
        "/api/v1/library/artists",
        headers=h1,
        json={"provider_artist_id": "art-1", "name": "A.R. Rahman"},
    )
    assert ar.status_code == 201

    spl = await client.post(
        "/api/v1/library/playlists/saved",
        headers=h1,
        json={"provider_playlist_id": "pl-1", "title": "Top Hits"},
    )
    assert spl.status_code == 201

    # Create custom user playlist and add song
    cpl = await client.post(
        "/api/v1/library/playlists",
        headers=h1,
        json={"name": "Morning Vibes", "description": "Chill tracks"},
    )
    assert cpl.status_code == 201
    pl_id = cpl.json()["id"]

    add_res = await client.post(
        f"/api/v1/library/playlists/{pl_id}/songs",
        headers=h1,
        json={"song_id": song_id},
    )
    assert add_res.status_code == 200
    assert add_res.json()["song_count"] == 1

    # User 2 cannot mutate or delete User 1's playlist
    assert (await client.delete(f"/api/v1/library/playlists/{pl_id}", headers=h2)).status_code == 404
    assert (await client.get("/api/v1/library/songs", headers=h2)).json()["pagination"]["total"] == 0

    # User 1 deletes song from library
    assert (await client.delete(f"/api/v1/library/songs/{song_id}", headers=h1)).status_code == 200
