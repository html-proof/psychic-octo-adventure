import uuid
from datetime import datetime, timezone

from sqlalchemy import delete, desc, func, select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.models.history import SearchHistory
from app.models.playback import ListeningHistory
from app.models.song import Song


class HistoryRepository:
    def __init__(self, session: AsyncSession) -> None:
        self.session = session

    async def add_search_history(
        self,
        *,
        user_id: uuid.UUID,
        search_query: str,
        search_type: str,
        results_count: int,
    ) -> SearchHistory:
        record = SearchHistory(
            id=uuid.uuid4(),
            user_id=user_id,
            search_query=search_query[:250],
            search_type=search_type[:32],
            results_count=max(0, results_count),
            searched_at=datetime.now(timezone.utc),
        )
        self.session.add(record)
        await self.session.flush()
        return record

    async def list_search_history(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> tuple[list[SearchHistory], int]:
        total = (
            await self.session.execute(
                select(func.count(SearchHistory.id)).where(SearchHistory.user_id == user_id)
            )
        ).scalar_one()
        stmt = (
            select(SearchHistory)
            .where(SearchHistory.user_id == user_id)
            .order_by(SearchHistory.searched_at.desc())
            .offset((page - 1) * page_size)
            .limit(page_size)
        )
        rows = list((await self.session.execute(stmt)).scalars().all())
        return rows, int(total)

    async def clear_search_history(self, user_id: uuid.UUID) -> int:
        result = await self.session.execute(
            delete(SearchHistory).where(SearchHistory.user_id == user_id)
        )
        return result.rowcount or 0

    async def list_listening_history(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> tuple[list[ListeningHistory], int]:
        total = (
            await self.session.execute(
                select(func.count(ListeningHistory.id)).where(ListeningHistory.user_id == user_id)
            )
        ).scalar_one()
        stmt = (
            select(ListeningHistory)
            .options(selectinload(ListeningHistory.song))
            .where(ListeningHistory.user_id == user_id)
            .order_by(ListeningHistory.updated_at.desc())
            .offset((page - 1) * page_size)
            .limit(page_size)
        )
        rows = list((await self.session.execute(stmt)).scalars().all())
        return rows, int(total)

    async def list_recently_played(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> tuple[list[ListeningHistory], int]:
        """Most recent session per distinct song."""
        total = (
            await self.session.execute(
                select(func.count(func.distinct(ListeningHistory.song_id))).where(
                    ListeningHistory.user_id == user_id
                )
            )
        ).scalar_one()
        subq = (
            select(
                ListeningHistory.id.label("hid"),
                func.row_number()
                .over(
                    partition_by=ListeningHistory.song_id,
                    order_by=ListeningHistory.updated_at.desc(),
                )
                .label("rn"),
            )
            .where(ListeningHistory.user_id == user_id)
            .subquery()
        )
        stmt = (
            select(ListeningHistory)
            .options(selectinload(ListeningHistory.song))
            .join(subq, ListeningHistory.id == subq.c.hid)
            .where(subq.c.rn == 1)
            .order_by(ListeningHistory.updated_at.desc())
            .offset((page - 1) * page_size)
            .limit(page_size)
        )
        rows = list((await self.session.execute(stmt)).scalars().all())
        return rows, int(total)

    async def list_most_played(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> tuple[list[tuple[Song, int, int, float, datetime]], int]:
        total = (
            await self.session.execute(
                select(func.count(func.distinct(ListeningHistory.song_id))).where(
                    ListeningHistory.user_id == user_id
                )
            )
        ).scalar_one()
        play_count = func.count(ListeningHistory.id).label("play_count")
        completed_count = func.count(ListeningHistory.id).filter(
            ListeningHistory.completed.is_(True)
        ).label("completed_count")
        total_listened = func.coalesce(func.sum(ListeningHistory.total_listened_seconds), 0.0).label(
            "total_listened_seconds"
        )
        last_played = func.max(ListeningHistory.updated_at).label("last_played_at")
        stmt = (
            select(Song, play_count, completed_count, total_listened, last_played)
            .join(ListeningHistory, ListeningHistory.song_id == Song.id)
            .where(ListeningHistory.user_id == user_id)
            .group_by(Song.id)
            .order_by(desc("play_count"), desc("total_listened_seconds"), desc("last_played_at"))
            .offset((page - 1) * page_size)
            .limit(page_size)
        )
        rows = [
            (row[0], int(row[1]), int(row[2]), float(row[3]), row[4])
            for row in (await self.session.execute(stmt)).all()
        ]
        return rows, int(total)

    async def clear_listening_history(self, user_id: uuid.UUID) -> int:
        result = await self.session.execute(
            delete(ListeningHistory).where(ListeningHistory.user_id == user_id)
        )
        return result.rowcount or 0

    async def delete_history_item(self, user_id: uuid.UUID, history_id: uuid.UUID) -> bool:
        """Deletes either a listening_history or search_history item owned by user_id."""
        res_listen = await self.session.execute(
            delete(ListeningHistory).where(
                ListeningHistory.id == history_id, ListeningHistory.user_id == user_id
            )
        )
        if (res_listen.rowcount or 0) > 0:
            return True
        res_search = await self.session.execute(
            delete(SearchHistory).where(
                SearchHistory.id == history_id, SearchHistory.user_id == user_id
            )
        )
        return (res_search.rowcount or 0) > 0

    async def get_recent_search_queries(self, user_id: uuid.UUID, limit: int = 30) -> list[str]:
        stmt = (
            select(SearchHistory.search_query)
            .where(SearchHistory.user_id == user_id)
            .order_by(SearchHistory.searched_at.desc())
            .limit(limit)
        )
        return list((await self.session.execute(stmt)).scalars().all())
