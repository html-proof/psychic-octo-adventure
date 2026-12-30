from fastapi import APIRouter

from app.api.v1 import (
    auth,
    history,
    library,
    music,
    onboarding,
    playback,
    recommendations,
    users,
)

api_v1_router = APIRouter()
api_v1_router.include_router(auth.router)
api_v1_router.include_router(users.router)
api_v1_router.include_router(onboarding.router)
api_v1_router.include_router(music.router)
api_v1_router.include_router(playback.router)
api_v1_router.include_router(history.router)
api_v1_router.include_router(library.router)
api_v1_router.include_router(recommendations.router)
