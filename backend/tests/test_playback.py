import uuid
from datetime import datetime, timedelta, timezone

import pytest
from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.playback import ListeningHistory, PlaybackEvent


@pytest.mark.asyncio
async def test_full_playback_lifecycle_and_reconstruction(
    client: AsyncClient, mock_firebase, db_session: AsyncSession
):
    mock_firebase.register_token("tok_pb1", uid="fb-pb-1", email="pb1@example.com")
    headers = {"Authorization": "Bearer tok_pb1"}

    # 1. Start song A
    start = await client.post(
        "/api/v1/playback/start",
        headers=headers,
        json={
            "provider_song_id": "song-alpha",
            "title": "Song Alpha",
            "artist_name": "Artist Alpha",
            "language": "Hindi",
            "genre": "Pop",
            "duration_seconds": 180,
            "device_type": "web",
            "idempotency_key": "pb-start-1",
        },
    )
    assert start.status_code == 201
    s_body = start.json()
    session_id = s_body["playback_session_id"]
    song_id = s_body["song_id"]
    assert s_body["playback_state"] == "playing"

    # Idempotent retry of start returns same session, no duplicate row
    start_dup = await client.post(
        "/api/v1/playback/start",
        headers=headers,
        json={
            "provider_song_id": "song-alpha",
            "idempotency_key": "pb-start-1",
        },
    )
    assert start_dup.status_code == 201
    assert start_dup.json()["playback_session_id"] == session_id
    assert start_dup.json()["duplicate_event_ignored"] is True

    # Simulate 30s elapsed on server clock for deterministic test
    lh = (
        await db_session.execute(
            select(ListeningHistory).where(ListeningHistory.playback_session_id == uuid.UUID(session_id))
        )
    ).scalar_one()
    t0 = datetime.now(timezone.utc) - timedelta(seconds=30)
    lh.started_at = t0
    lh.last_tick_at = t0
    await db_session.commit()

    # 2. Progress with absurdly inflated client delta -> server rejects inflation
    prog = await client.post(
        "/api/v1/playback/progress",
        headers=headers,
        json={
            "playback_session_id": session_id,
            "position_seconds": 30.0,
            "reported_listened_delta_seconds": 9999.0,
        },
    )
    assert prog.status_code == 200
    listened_after_30 = prog.json()["total_listened_seconds"]
    assert 29.0 <= listened_after_30 <= 38.0

    # 3. Pause
    pause = await client.post(
        "/api/v1/playback/event",
        headers=headers,
        json={
            "playback_session_id": session_id,
            "event_type": "pause",
            "position_seconds": 32.0,
            "idempotency_key": "pb-pause-1",
        },
    )
    assert pause.status_code == 200
    assert pause.json()["playback_state"] == "paused"
    listened_at_pause = pause.json()["total_listened_seconds"]

    # Simulate 120s spent PAUSED -> must NOT count toward listening duration!
    lh = (
        await db_session.execute(
            select(ListeningHistory).where(ListeningHistory.playback_session_id == uuid.UUID(session_id))
        )
    ).scalar_one()
    lh.last_tick_at = datetime.now(timezone.utc) - timedelta(seconds=120)
    await db_session.commit()

    # Duplicate pause event is ignored cleanly
    pause_dup = await client.post(
        "/api/v1/playback/event",
        headers=headers,
        json={
            "playback_session_id": session_id,
            "event_type": "pause",
            "position_seconds": 32.0,
            "idempotency_key": "pb-pause-1",
        },
    )
    assert pause_dup.json()["duplicate_event_ignored"] is True

    # 4. Resume -> paused duration not added
    resume = await client.post(
        "/api/v1/playback/event",
        headers=headers,
        json={
            "playback_session_id": session_id,
            "event_type": "resume",
            "position_seconds": 32.0,
            "idempotency_key": "pb-resume-1",
        },
    )
    assert resume.status_code == 200
    assert resume.json()["playback_state"] == "playing"
    assert resume.json()["total_listened_seconds"] == pytest.approx(listened_at_pause, abs=0.05)

    # 5. Seek forward
    seek = await client.post(
        "/api/v1/playback/event",
        headers=headers,
        json={
            "playback_session_id": session_id,
            "event_type": "seek",
            "position_seconds": 90.0,
            "idempotency_key": "pb-seek-1",
        },
    )
    assert seek.status_code == 200
    assert seek.json()["last_position_seconds"] == 90.0
    assert seek.json()["completion_percentage"] == 50.0

    # Verify continue-listening returns Song Alpha at 90s
    cl = await client.get("/api/v1/playback/continue-listening", headers=headers)
    assert cl.status_code == 200
    assert len(cl.json()) == 1
    assert cl.json()[0]["last_position_seconds"] == 90.0

    # 6. Skip Song Alpha
    skip = await client.post(
        "/api/v1/playback/event",
        headers=headers,
        json={
            "playback_session_id": session_id,
            "event_type": "skip",
            "position_seconds": 92.0,
            "idempotency_key": "pb-skip-1",
        },
    )
    assert skip.status_code == 200
    assert skip.json()["skipped"] is True

    # 7. Single logical listening_history row per playback session
    lh_rows = (
        await db_session.execute(
            select(ListeningHistory).where(ListeningHistory.playback_session_id == uuid.UUID(session_id))
        )
    ).scalars().all()
    assert len(lh_rows) == 1

    # 8. Start Song Beta & complete it
    start2 = await client.post(
        "/api/v1/playback/start",
        headers=headers,
        json={
            "provider_song_id": "song-beta",
            "title": "Song Beta",
            "duration_seconds": 120,
            "idempotency_key": "pb-start-2",
        },
    )
    sid2 = start2.json()["playback_session_id"]
    comp = await client.post(
        "/api/v1/playback/complete",
        headers=headers,
        json={
            "playback_session_id": sid2,
            "position_seconds": 120.0,
            "idempotency_key": "pb-complete-2",
        },
    )
    assert comp.status_code == 200
    assert comp.json()["completed"] is True
    assert comp.json()["completion_percentage"] == 100.0

    # 9. Reconstruct Song Alpha timeline from append-only events
    recon = await client.get(f"/api/v1/playback/sessions/{session_id}", headers=headers)
    assert recon.status_code == 200
    r_body = recon.json()
    assert r_body["event_count"] == 5  # play, pause, resume, seek, skip
    assert r_body["skipped"] is True
    assert r_body["reconstructed_position_seconds"] == 92.0

    # 10. Cross-user isolation: User B cannot access or mutate User A's session
    mock_firebase.register_token("tok_pb2", uid="fb-pb-2", email="pb2@example.com")
    headers2 = {"Authorization": "Bearer tok_pb2"}
    r_other = await client.get(f"/api/v1/playback/sessions/{session_id}", headers=headers2)
    assert r_other.status_code == 404
    r_other_ev = await client.post(
        "/api/v1/playback/event",
        headers=headers2,
        json={
            "playback_session_id": session_id,
            "event_type": "pause",
            "position_seconds": 10.0,
            "idempotency_key": "evil-pause",
        },
    )
    assert r_other_ev.status_code == 404
    assert song_id is not None

    # Verify events stored cleanly in PG
    ev_rows = (
        await db_session.execute(
            select(PlaybackEvent).where(PlaybackEvent.playback_session_id == uuid.UUID(session_id))
        )
    ).scalars().all()
    assert len(ev_rows) == 5
