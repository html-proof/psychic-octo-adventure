import uuid

import pytest
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.history import SearchHistory
from app.models.playback import ListeningHistory, PlaybackEvent
from app.models.song import Song
from app.models.user import User
from app.repositories.music_repository import MusicRepository
from app.repositories.user_repository import UserRepository


@pytest.mark.asyncio
async def test_user_uuid_and_duplicate_firebase_uid_constraint(db_session: AsyncSession):
    u1 = User(id=uuid.uuid4(), firebase_uid="dup-uid-1", email="one@example.com")
    db_session.add(u1)
    await db_session.commit()

    u2 = User(id=uuid.uuid4(), firebase_uid="dup-uid-1", email="two@example.com")
    db_session.add(u2)
    with pytest.raises(IntegrityError):
        await db_session.commit()
    await db_session.rollback()


@pytest.mark.asyncio
async def test_song_unique_provider_constraint_and_upsert(db_session: AsyncSession):
    repo = MusicRepository(db_session)
    s1 = await repo.upsert_song(
        provider="gaana",
        provider_song_id="unique-track",
        title="Track V1",
        artist_name="Artist A",
        duration=200,
    )
    s2 = await repo.upsert_song(
        provider="gaana",
        provider_song_id="unique-track",
        title="Track V2",
        language="Hindi",
    )
    await db_session.commit()
    assert s1.id == s2.id
    rows = (await db_session.execute(select(Song))).scalars().all()
    assert len(rows) == 1
    assert rows[0].language == "Hindi"


@pytest.mark.asyncio
async def test_foreign_key_and_check_constraints(db_session: AsyncSession):
    # Invalid FK on search_history
    bad_search = SearchHistory(
        id=uuid.uuid4(),
        user_id=uuid.uuid4(),
        search_query="test",
        search_type="songs",
        results_count=1,
    )
    db_session.add(bad_search)
    with pytest.raises(IntegrityError):
        await db_session.commit()
    await db_session.rollback()

    # Create valid user & song
    user, _ = await UserRepository(db_session).upsert_firebase_user(
        firebase_uid="fk-user",
        email="fk@example.com",
        email_verified=True,
        display_name="FK",
        profile_image=None,
    )
    song = await MusicRepository(db_session).upsert_song(
        provider="gaana", provider_song_id="fk-song", title="FK Song", duration=180
    )
    await db_session.commit()
    user_id = user.id
    song_id = song.id

    # Invalid event_type check constraint
    bad_event = PlaybackEvent(
        id=uuid.uuid4(),
        user_id=user_id,
        song_id=song_id,
        playback_session_id=uuid.uuid4(),
        event_type="invalid_event",
        position_seconds=10.0,
        idempotency_key="bad-ev-1",
    )
    db_session.add(bad_event)
    with pytest.raises(IntegrityError):
        await db_session.commit()
    await db_session.rollback()

    # Duplicate idempotency_key per user rejected by DB constraint
    ev1 = PlaybackEvent(
        id=uuid.uuid4(),
        user_id=user_id,
        song_id=song_id,
        playback_session_id=uuid.uuid4(),
        event_type="play",
        position_seconds=0.0,
        idempotency_key="same-idem-key",
    )
    ev2 = PlaybackEvent(
        id=uuid.uuid4(),
        user_id=user_id,
        song_id=song_id,
        playback_session_id=uuid.uuid4(),
        event_type="pause",
        position_seconds=5.0,
        idempotency_key="same-idem-key",
    )
    db_session.add(ev1)
    await db_session.commit()
    db_session.add(ev2)
    with pytest.raises(IntegrityError):
        await db_session.commit()
    await db_session.rollback()

    # Cascade delete user removes search & listening records while keeping shared song
    db_session.add(
        ListeningHistory(
            id=uuid.uuid4(),
            user_id=user_id,
            song_id=song_id,
            playback_session_id=uuid.uuid4(),
            last_position_seconds=10.0,
            total_listened_seconds=10.0,
            completion_percentage=5.5,
        )
    )
    await db_session.commit()
    user_obj = (await db_session.execute(select(User).where(User.id == user_id))).scalar_one()
    await db_session.delete(user_obj)
    await db_session.commit()

    assert (await db_session.execute(select(ListeningHistory))).scalars().all() == []
    assert (await db_session.execute(select(PlaybackEvent))).scalars().all() == []
    assert len((await db_session.execute(select(Song))).scalars().all()) == 1
