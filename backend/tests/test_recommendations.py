import pytest
from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession

from app.repositories.music_repository import MusicRepository


@pytest.mark.asyncio
async def test_personalized_recommendations_differ_by_user_and_handle_cold_start(
    client: AsyncClient, mock_firebase, db_session: AsyncSession
):
    repo = MusicRepository(db_session)
    hindi_song_1 = await repo.upsert_song(
        provider="gaana",
        provider_song_id="rec-hi-1",
        title="Kesariya Nights",
        artist_name="Arijit Singh",
        language="Hindi",
        genre="Romantic",
        duration=240,
    )
    hindi_song_2 = await repo.upsert_song(
        provider="gaana",
        provider_song_id="rec-hi-2",
        title="Skipped Sad Track",
        artist_name="Random Artist",
        language="Hindi",
        genre="Romantic",
        duration=200,
    )
    english_song_1 = await repo.upsert_song(
        provider="gaana",
        provider_song_id="rec-en-1",
        title="Starboy Remix",
        artist_name="The Weeknd",
        language="English",
        genre="Hip Hop",
        duration=220,
    )
    await db_session.commit()

    # User 1: Hindi Romantic / Arijit Singh fan, completes hi_1, skips hi_2
    mock_firebase.register_token("tok_r1", uid="fb-r1", email="r1@example.com")
    h1 = {"Authorization": "Bearer tok_r1"}
    await client.post(
        "/api/v1/onboarding/complete",
        headers=h1,
        json={
            "preferred_languages": ["Hindi"],
            "preferred_genres": ["Romantic"],
            "preferred_artists": [{"id": "2", "name": "Arijit Singh"}],
        },
    )
    st1 = await client.post(
        "/api/v1/playback/start",
        headers=h1,
        json={"song_id": str(hindi_song_1.id), "idempotency_key": "r1-p1"},
    )
    await client.post(
        "/api/v1/playback/complete",
        headers=h1,
        json={"playback_session_id": st1.json()["playback_session_id"], "position_seconds": 240, "idempotency_key": "r1-c1"},
    )
    st2 = await client.post(
        "/api/v1/playback/start",
        headers=h1,
        json={"song_id": str(hindi_song_2.id), "idempotency_key": "r1-p2"},
    )
    await client.post(
        "/api/v1/playback/event",
        headers=h1,
        json={
            "playback_session_id": st2.json()["playback_session_id"],
            "event_type": "skip",
            "position_seconds": 8,
            "idempotency_key": "r1-s2",
        },
    )
    await client.post(
        "/api/v1/library/songs",
        headers=h1,
        json={"song_id": str(hindi_song_1.id), "is_favorite": True},
    )

    # User 2: English Hip Hop / The Weeknd fan
    mock_firebase.register_token("tok_r2", uid="fb-r2", email="r2@example.com")
    h2 = {"Authorization": "Bearer tok_r2"}
    await client.post(
        "/api/v1/onboarding/complete",
        headers=h2,
        json={
            "preferred_languages": ["English"],
            "preferred_genres": ["Hip Hop"],
            "preferred_artists": [{"id": "770", "name": "The Weeknd"}],
        },
    )

    # User 3: Cold start (no onboarding, no history)
    mock_firebase.register_token("tok_r3", uid="fb-r3", email="r3@example.com")
    h3 = {"Authorization": "Bearer tok_r3"}

    rec1 = (await client.get("/api/v1/recommendations?limit=5", headers=h1)).json()
    rec2 = (await client.get("/api/v1/recommendations?limit=5", headers=h2)).json()
    rec3 = (await client.get("/api/v1/recommendations?limit=5", headers=h3)).json()

    # Check all 8 categories present
    expected_categories = {
        "recommended_for_you",
        "based_on_listening_history",
        "because_you_like_artist",
        "recently_played",
        "trending_in_your_language",
        "discover_new_music",
        "similar_songs",
        "continue_listening",
    }
    assert {s["category"] for s in rec1["sections"]} == expected_categories
    assert rec1["is_cold_start"] is False
    assert rec3["is_cold_start"] is True
    assert rec1["algorithm"] == "rule_based_v1"

    top1 = [item["song"]["provider_song_id"] for item in rec1["sections"][0]["items"]]
    top2 = [item["song"]["provider_song_id"] for item in rec2["sections"][0]["items"]]
    assert top1[0] == "rec-hi-1"
    assert top2[0] == "rec-en-1"
    assert top1.index("rec-hi-1") < top1.index("rec-hi-2")  # skipped track demoted

    # Cold start still receives fallback songs
    assert len(rec3["sections"][0]["items"]) == 3

    # Log recommendation interaction (dismiss english_song_1 for user 2)
    inter = await client.post(
        "/api/v1/recommendations/interactions",
        headers=h2,
        json={
            "song_id": str(english_song_1.id),
            "category": "recommended_for_you",
            "interaction_type": "dismiss",
        },
    )
    assert inter.status_code == 201

    rec2_after = (await client.get("/api/v1/recommendations?limit=5", headers=h2)).json()
    top2_after = [item["song"]["provider_song_id"] for item in rec2_after["sections"][0]["items"]]
    assert "rec-en-1" not in top2_after
