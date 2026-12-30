import uuid
from datetime import datetime, timezone

from sqlalchemy import select
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.preferences import UserPreferences
from app.models.user import User


class UserRepository:
    def __init__(self, session: AsyncSession) -> None:
        self.session = session

    async def get_by_id(self, user_id: uuid.UUID) -> User | None:
        result = await self.session.execute(select(User).where(User.id == user_id))
        return result.scalar_one_or_none()

    async def get_by_firebase_uid(self, firebase_uid: str) -> User | None:
        result = await self.session.execute(select(User).where(User.firebase_uid == firebase_uid))
        return result.scalar_one_or_none()

    async def upsert_firebase_user(
        self,
        *,
        firebase_uid: str,
        email: str | None,
        email_verified: bool,
        display_name: str | None,
        profile_image: str | None,
    ) -> tuple[User, bool]:
        """
        Concurrency-safe upsert keyed strictly on `firebase_uid`.
        Generates an application UUID on insert; never duplicates a firebase_uid row.
        Returns `(user, is_new_user)`.
        """
        now = datetime.now(timezone.utc)
        existing = await self.get_by_firebase_uid(firebase_uid)
        if existing is not None:
            existing.last_login_at = now
            if email is not None:
                existing.email = email
                existing.email_verified = email_verified
            if display_name and not existing.display_name:
                existing.display_name = display_name
            if profile_image:
                existing.profile_image = profile_image
            existing.updated_at = now
            await self.session.flush()
            return existing, False

        stmt = (
            pg_insert(User)
            .values(
                id=uuid.uuid4(),
                firebase_uid=firebase_uid,
                email=email,
                email_verified=email_verified,
                display_name=display_name,
                profile_image=profile_image,
                onboarding_completed=False,
                is_active=True,
                last_login_at=now,
                created_at=now,
                updated_at=now,
            )
            .on_conflict_do_nothing(index_elements=["firebase_uid"])
            .returning(User.id)
        )
        inserted_id = (await self.session.execute(stmt)).scalar_one_or_none()
        if inserted_id is not None:
            user = await self.get_by_id(inserted_id)
            assert user is not None
            return user, True

        # Race condition: another concurrent request inserted the same firebase_uid
        existing = await self.get_by_firebase_uid(firebase_uid)
        assert existing is not None
        existing.last_login_at = now
        existing.updated_at = now
        await self.session.flush()
        return existing, False

    async def update_profile(
        self,
        user: User,
        *,
        display_name: str | None = None,
        profile_image: str | None = None,
        preferred_language: str | None = None,
        fields_set: set[str] | None = None,
    ) -> User:
        fields = fields_set if fields_set is not None else {"display_name", "profile_image", "preferred_language"}
        if "display_name" in fields:
            user.display_name = display_name
        if "profile_image" in fields:
            user.profile_image = profile_image
        if "preferred_language" in fields:
            user.preferred_language = preferred_language
        user.updated_at = datetime.now(timezone.utc)
        await self.session.flush()
        return user

    async def mark_logout(self, user: User) -> User:
        now = datetime.now(timezone.utc)
        user.last_logout_at = now
        user.updated_at = now
        await self.session.flush()
        return user

    async def get_preferences(self, user_id: uuid.UUID) -> UserPreferences | None:
        result = await self.session.execute(
            select(UserPreferences).where(UserPreferences.user_id == user_id)
        )
        return result.scalar_one_or_none()

    async def upsert_preferences(
        self,
        user_id: uuid.UUID,
        *,
        preferred_languages: list[str],
        preferred_artists: list[dict],
        preferred_genres: list[str],
    ) -> UserPreferences:
        now = datetime.now(timezone.utc)
        stmt = (
            pg_insert(UserPreferences)
            .values(
                id=uuid.uuid4(),
                user_id=user_id,
                preferred_languages=preferred_languages,
                preferred_artists=preferred_artists,
                preferred_genres=preferred_genres,
                created_at=now,
                updated_at=now,
            )
            .on_conflict_do_update(
                constraint="uq_user_preferences_user_id",
                set_={
                    "preferred_languages": preferred_languages,
                    "preferred_artists": preferred_artists,
                    "preferred_genres": preferred_genres,
                    "updated_at": now,
                },
            )
            .returning(UserPreferences)
        )
        result = await self.session.execute(stmt, execution_options={"populate_existing": True})
        return result.scalar_one()

    async def delete_user(self, user: User) -> None:
        await self.session.delete(user)
        await self.session.flush()
