import pytest
from httpx import AsyncClient


@pytest.mark.asyncio
async def test_onboarding_preferences_and_user_profile_stats(client: AsyncClient, mock_firebase):
    # Public onboarding catalog endpoints
    langs = await client.get("/api/v1/onboarding/languages")
    assert langs.status_code == 200
    assert any(l["name"] == "Hindi" for l in langs.json())

    genres = await client.get("/api/v1/onboarding/genres")
    assert genres.status_code == 200
    assert any(g["slug"] == "hip-hop" for g in genres.json())

    artists = await client.get("/api/v1/onboarding/artists?language=Hindi")
    assert artists.status_code == 200
    assert all(a["language"] == "Hindi" for a in artists.json())

    mock_firebase.register_token("tok_u1", uid="fb-u1", email="u1@example.com", display_name="User One")
    headers = {"Authorization": "Bearer tok_u1"}

    # Complete onboarding
    done = await client.post(
        "/api/v1/onboarding/complete",
        headers=headers,
        json={
            "preferred_languages": ["Hindi", "English"],
            "preferred_genres": ["Romantic", "Pop"],
            "preferred_artists": [{"id": "2", "seokey": "arijit-singh", "name": "Arijit Singh"}],
        },
    )
    assert done.status_code == 200
    assert done.json()["onboarding_completed"] is True
    assert done.json()["preferred_language"] == "Hindi"

    # Verify me reflects onboarding complete and allows profile update
    upd = await client.put(
        "/api/v1/users/me",
        headers=headers,
        json={"display_name": "Updated Name"},
    )
    assert upd.status_code == 200
    assert upd.json()["display_name"] == "Updated Name"

    # Update preferences
    pref_upd = await client.put(
        "/api/v1/users/me/preferences",
        headers=headers,
        json={
            "preferred_languages": ["Tamil"],
            "preferred_genres": ["Classical"],
            "preferred_artists": [{"id": "1", "seokey": "ar-rahman", "name": "A.R. Rahman"}],
        },
    )
    assert pref_upd.status_code == 200
    assert pref_upd.json()["preferred_languages"] == ["Tamil"]

    # Stats
    stats = await client.get("/api/v1/users/me/stats", headers=headers)
    assert stats.status_code == 200
    assert stats.json()["total_plays"] == 0
