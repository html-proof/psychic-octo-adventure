import uuid

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import NotFoundError
from app.repositories.history_repository import HistoryRepository
from app.schemas.common import MessageResponse, PaginatedResponse, PaginationMeta
from app.schemas.history import ListeningHistoryItem, MostPlayedItem, SearchHistoryItem
from app.schemas.playback import PlaybackSongSummary


class HistoryService:
    def __init__(self, session: AsyncSession) -> None:
        self.session = session
        self.repo = HistoryRepository(session)

    async def get_search_history(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> PaginatedResponse[SearchHistoryItem]:
        rows, total = await self.repo.list_search_history(user_id, page=page, page_size=page_size)
        return PaginatedResponse(
            items=[SearchHistoryItem.model_validate(r) for r in rows],
            pagination=PaginationMeta(
                page=page,
                page_size=page_size,
                total=total,
                has_next=(page * page_size) < total,
            ),
        )

    async def get_listening_history(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> PaginatedResponse[ListeningHistoryItem]:
        rows, total = await self.repo.list_listening_history(user_id, page=page, page_size=page_size)
        items = [
            ListeningHistoryItem(
                id=r.id,
                playback_session_id=r.playback_session_id,
                song_id=r.song_id,
                song=PlaybackSongSummary.model_validate(r.song),
                started_at=r.started_at,
                last_position_seconds=round(r.last_position_seconds, 2),
                total_listened_seconds=round(r.total_listened_seconds, 2),
                completion_percentage=round(r.completion_percentage, 2),
                completed=r.completed,
                skipped=r.skipped,
                playback_state=r.playback_state,
                updated_at=r.updated_at,
            )
            for r in rows
            if r.song is not None
        ]
        return PaginatedResponse(
            items=items,
            pagination=PaginationMeta(
                page=page,
                page_size=page_size,
                total=total,
                has_next=(page * page_size) < total,
            ),
        )

    async def get_recently_played(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> PaginatedResponse[ListeningHistoryItem]:
        rows, total = await self.repo.list_recently_played(user_id, page=page, page_size=page_size)
        items = [
            ListeningHistoryItem(
                id=r.id,
                playback_session_id=r.playback_session_id,
                song_id=r.song_id,
                song=PlaybackSongSummary.model_validate(r.song),
                started_at=r.started_at,
                last_position_seconds=round(r.last_position_seconds, 2),
                total_listened_seconds=round(r.total_listened_seconds, 2),
                completion_percentage=round(r.completion_percentage, 2),
                completed=r.completed,
                skipped=r.skipped,
                playback_state=r.playback_state,
                updated_at=r.updated_at,
            )
            for r in rows
            if r.song is not None
        ]
        return PaginatedResponse(
            items=items,
            pagination=PaginationMeta(
                page=page,
                page_size=page_size,
                total=total,
                has_next=(page * page_size) < total,
            ),
        )

    async def get_most_played(
        self, user_id: uuid.UUID, *, page: int, page_size: int
    ) -> PaginatedResponse[MostPlayedItem]:
        rows, total = await self.repo.list_most_played(user_id, page=page, page_size=page_size)
        items = [
            MostPlayedItem(
                song=PlaybackSongSummary.model_validate(song),
                play_count=play_count,
                completed_count=completed_count,
                total_listened_seconds=round(total_listened, 2),
                last_played_at=last_played,
            )
            for song, play_count, completed_count, total_listened, last_played in rows
        ]
        return PaginatedResponse(
            items=items,
            pagination=PaginationMeta(
                page=page,
                page_size=page_size,
                total=total,
                has_next=(page * page_size) < total,
            ),
        )

    async def clear_search_history(self, user_id: uuid.UUID) -> MessageResponse:
        deleted = await self.repo.clear_search_history(user_id)
        await self.session.commit()
        return MessageResponse(message="Search history cleared.", deleted_count=deleted)

    async def clear_listening_history(self, user_id: uuid.UUID) -> MessageResponse:
        deleted = await self.repo.clear_listening_history(user_id)
        await self.session.commit()
        return MessageResponse(message="Listening history cleared.", deleted_count=deleted)

    async def delete_history_item(self, user_id: uuid.UUID, history_id: uuid.UUID) -> MessageResponse:
        deleted = await self.repo.delete_history_item(user_id, history_id)
        if not deleted:
            raise NotFoundError("History item not found.")
        await self.session.commit()
        return MessageResponse(message="History item deleted.", deleted_count=1)
