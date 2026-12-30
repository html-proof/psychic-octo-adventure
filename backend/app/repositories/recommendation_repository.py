import uuid
from datetime import datetime, timezone
from typing import Any

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.recommendation import RecommendationInteraction


class RecommendationRepository:
    def __init__(self, session: AsyncSession) -> None:
        self.session = session

    async def log_interaction(
        self,
        *,
        user_id: uuid.UUID,
        song_id: uuid.UUID,
        category: str,
        interaction_type: str,
        algorithm_version: str = "rule_based_v1",
        metadata: dict[str, Any] | None = None,
    ) -> RecommendationInteraction:
        record = RecommendationInteraction(
            id=uuid.uuid4(),
            user_id=user_id,
            song_id=song_id,
            category=category,
            interaction_type=interaction_type,
            algorithm_version=algorithm_version,
            metadata=metadata or {},
            created_at=datetime.now(timezone.utc),
        )
        self.session.add(record)
        await self.session.flush()
        return record

    async def list_interactions_for_user(
        self, user_id: uuid.UUID, limit: int = 500
    ) -> list[RecommendationInteraction]:
        stmt = (
            select(RecommendationInteraction)
            .where(RecommendationInteraction.user_id == user_id)
            .order_by(RecommendationInteraction.created_at.desc())
            .limit(limit)
        )
        return list((await self.session.execute(stmt)).scalars().all())
