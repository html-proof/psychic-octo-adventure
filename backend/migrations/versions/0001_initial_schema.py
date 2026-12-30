"""Initial schema for music application backend.

Revision ID: 0001_initial_schema
Revises:
Create Date: 2026-12-30
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision: str = "0001_initial_schema"
down_revision: Union[str, None] = None
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    op.create_table(
        "users",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("firebase_uid", sa.String(length=128), nullable=False),
        sa.Column("email", sa.String(length=320), nullable=True),
        sa.Column("email_verified", sa.Boolean(), server_default="false", nullable=False),
        sa.Column("display_name", sa.String(length=200), nullable=True),
        sa.Column("profile_image", sa.Text(), nullable=True),
        sa.Column("preferred_language", sa.String(length=64), nullable=True),
        sa.Column("onboarding_completed", sa.Boolean(), server_default="false", nullable=False),
        sa.Column("is_active", sa.Boolean(), server_default="true", nullable=False),
        sa.Column("last_login_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("last_logout_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.PrimaryKeyConstraint("id", name="pk_users"),
        sa.UniqueConstraint("firebase_uid", name="uq_users_firebase_uid"),
    )
    op.create_index("ix_users_firebase_uid", "users", ["firebase_uid"], unique=True)
    op.create_index("ix_users_email_lower", "users", ["email"], unique=False)
    op.create_index("ix_users_is_active", "users", ["is_active"], unique=False)

    op.create_table(
        "songs",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("provider", sa.String(length=32), nullable=False),
        sa.Column("provider_song_id", sa.String(length=200), nullable=False),
        sa.Column("title", sa.String(length=500), nullable=False),
        sa.Column("artist_name", sa.String(length=500), nullable=True),
        sa.Column("album_name", sa.String(length=500), nullable=True),
        sa.Column("album_id", sa.String(length=200), nullable=True),
        sa.Column("language", sa.String(length=64), nullable=True),
        sa.Column("genre", sa.String(length=256), nullable=True),
        sa.Column("duration", sa.Integer(), nullable=True),
        sa.Column("artwork_url", sa.Text(), nullable=True),
        sa.Column("metadata", postgresql.JSONB(astext_type=sa.Text()), server_default="{}", nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.CheckConstraint("duration IS NULL OR duration >= 0", name="ck_songs_duration_non_negative"),
        sa.PrimaryKeyConstraint("id", name="pk_songs"),
        sa.UniqueConstraint("provider", "provider_song_id", name="uq_songs_provider_song_id"),
    )
    op.create_index("ix_songs_language", "songs", ["language"], unique=False)
    op.create_index("ix_songs_genre", "songs", ["genre"], unique=False)
    op.create_index("ix_songs_artist_name", "songs", ["artist_name"], unique=False)
    op.create_index("ix_songs_title", "songs", ["title"], unique=False)

    op.create_table(
        "user_preferences",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("preferred_languages", postgresql.JSONB(astext_type=sa.Text()), server_default="[]", nullable=False),
        sa.Column("preferred_artists", postgresql.JSONB(astext_type=sa.Text()), server_default="[]", nullable=False),
        sa.Column("preferred_genres", postgresql.JSONB(astext_type=sa.Text()), server_default="[]", nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], name="fk_user_preferences_user_id_users", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_user_preferences"),
        sa.UniqueConstraint("user_id", name="uq_user_preferences_user_id"),
    )
    op.create_index("ix_user_preferences_user_id", "user_preferences", ["user_id"], unique=False)

    op.create_table(
        "search_history",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("search_query", sa.String(length=250), nullable=False),
        sa.Column("search_type", sa.String(length=32), server_default="all", nullable=False),
        sa.Column("results_count", sa.Integer(), server_default="0", nullable=False),
        sa.Column("searched_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.CheckConstraint("results_count >= 0", name="ck_search_history_results_count_non_negative"),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], name="fk_search_history_user_id_users", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_search_history"),
    )
    op.create_index("ix_search_history_user_id", "search_history", ["user_id"], unique=False)
    op.create_index("ix_search_history_user_searched_at", "search_history", ["user_id", "searched_at"], unique=False)

    op.create_table(
        "listening_history",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("song_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("playback_session_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("started_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("last_position_seconds", sa.Float(), server_default="0", nullable=False),
        sa.Column("total_listened_seconds", sa.Float(), server_default="0", nullable=False),
        sa.Column("completion_percentage", sa.Float(), server_default="0", nullable=False),
        sa.Column("completed", sa.Boolean(), server_default="false", nullable=False),
        sa.Column("skipped", sa.Boolean(), server_default="false", nullable=False),
        sa.Column("playback_state", sa.String(length=16), server_default="playing", nullable=False),
        sa.Column("last_tick_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("device_type", sa.String(length=64), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.CheckConstraint("last_position_seconds >= 0", name="ck_listening_history_last_position_non_negative"),
        sa.CheckConstraint("total_listened_seconds >= 0", name="ck_listening_history_total_listened_non_negative"),
        sa.CheckConstraint(
            "completion_percentage >= 0 AND completion_percentage <= 100",
            name="ck_listening_history_completion_percentage_range",
        ),
        sa.CheckConstraint(
            "playback_state IN ('playing', 'paused', 'stopped', 'completed')",
            name="ck_listening_history_valid_playback_state",
        ),
        sa.ForeignKeyConstraint(["song_id"], ["songs.id"], name="fk_listening_history_song_id_songs", ondelete="CASCADE"),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], name="fk_listening_history_user_id_users", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_listening_history"),
        sa.UniqueConstraint("playback_session_id", name="uq_listening_history_playback_session_id"),
    )
    op.create_index("ix_listening_history_user_id", "listening_history", ["user_id"], unique=False)
    op.create_index("ix_listening_history_song_id", "listening_history", ["song_id"], unique=False)
    op.create_index("ix_listening_history_user_updated_at", "listening_history", ["user_id", "updated_at"], unique=False)
    op.create_index("ix_listening_history_user_song", "listening_history", ["user_id", "song_id"], unique=False)
    op.create_index("ix_listening_history_user_completed", "listening_history", ["user_id", "completed"], unique=False)

    op.create_table(
        "playback_events",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("song_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("playback_session_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("event_type", sa.String(length=16), nullable=False),
        sa.Column("position_seconds", sa.Float(), server_default="0", nullable=False),
        sa.Column("occurred_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("device_type", sa.String(length=64), nullable=True),
        sa.Column("metadata", postgresql.JSONB(astext_type=sa.Text()), server_default="{}", nullable=False),
        sa.Column("idempotency_key", sa.String(length=128), nullable=False),
        sa.CheckConstraint("position_seconds >= 0", name="ck_playback_events_position_seconds_non_negative"),
        sa.CheckConstraint(
            "event_type IN ('play', 'pause', 'resume', 'seek', 'skip', 'next', 'previous', 'completed', 'stopped')",
            name="ck_playback_events_valid_event_type",
        ),
        sa.ForeignKeyConstraint(["song_id"], ["songs.id"], name="fk_playback_events_song_id_songs", ondelete="CASCADE"),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], name="fk_playback_events_user_id_users", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_playback_events"),
        sa.UniqueConstraint("user_id", "idempotency_key", name="uq_playback_events_user_idempotency"),
    )
    op.create_index("ix_playback_events_session_occurred", "playback_events", ["playback_session_id", "occurred_at"], unique=False)
    op.create_index("ix_playback_events_user_occurred", "playback_events", ["user_id", "occurred_at"], unique=False)
    op.create_index("ix_playback_events_user_song", "playback_events", ["user_id", "song_id"], unique=False)

    op.create_table(
        "user_library",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("song_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("is_favorite", sa.Boolean(), server_default="true", nullable=False),
        sa.Column("added_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.ForeignKeyConstraint(["song_id"], ["songs.id"], name="fk_user_library_song_id_songs", ondelete="CASCADE"),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], name="fk_user_library_user_id_users", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_user_library"),
        sa.UniqueConstraint("user_id", "song_id", name="uq_user_library_user_song"),
    )
    op.create_index("ix_user_library_user_favorite", "user_library", ["user_id", "is_favorite"], unique=False)
    op.create_index("ix_user_library_user_added", "user_library", ["user_id", "added_at"], unique=False)

    op.create_table(
        "saved_albums",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("provider", sa.String(length=32), nullable=False),
        sa.Column("provider_album_id", sa.String(length=200), nullable=False),
        sa.Column("title", sa.String(length=500), nullable=False),
        sa.Column("artist_name", sa.String(length=500), nullable=True),
        sa.Column("artwork_url", sa.Text(), nullable=True),
        sa.Column("metadata", postgresql.JSONB(astext_type=sa.Text()), server_default="{}", nullable=False),
        sa.Column("added_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], name="fk_saved_albums_user_id_users", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_saved_albums"),
        sa.UniqueConstraint("user_id", "provider", "provider_album_id", name="uq_saved_albums_user_provider_id"),
    )
    op.create_index("ix_saved_albums_user_added", "saved_albums", ["user_id", "added_at"], unique=False)

    op.create_table(
        "saved_artists",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("provider", sa.String(length=32), nullable=False),
        sa.Column("provider_artist_id", sa.String(length=200), nullable=False),
        sa.Column("name", sa.String(length=500), nullable=False),
        sa.Column("artwork_url", sa.Text(), nullable=True),
        sa.Column("metadata", postgresql.JSONB(astext_type=sa.Text()), server_default="{}", nullable=False),
        sa.Column("added_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], name="fk_saved_artists_user_id_users", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_saved_artists"),
        sa.UniqueConstraint("user_id", "provider", "provider_artist_id", name="uq_saved_artists_user_provider_id"),
    )
    op.create_index("ix_saved_artists_user_added", "saved_artists", ["user_id", "added_at"], unique=False)

    op.create_table(
        "saved_playlists",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("provider", sa.String(length=32), nullable=False),
        sa.Column("provider_playlist_id", sa.String(length=200), nullable=False),
        sa.Column("title", sa.String(length=500), nullable=False),
        sa.Column("artwork_url", sa.Text(), nullable=True),
        sa.Column("metadata", postgresql.JSONB(astext_type=sa.Text()), server_default="{}", nullable=False),
        sa.Column("added_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], name="fk_saved_playlists_user_id_users", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_saved_playlists"),
        sa.UniqueConstraint("user_id", "provider", "provider_playlist_id", name="uq_saved_playlists_user_provider_id"),
    )
    op.create_index("ix_saved_playlists_user_added", "saved_playlists", ["user_id", "added_at"], unique=False)

    op.create_table(
        "user_playlists",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("name", sa.String(length=200), nullable=False),
        sa.Column("description", sa.Text(), nullable=True),
        sa.Column("is_public", sa.Boolean(), server_default="false", nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], name="fk_user_playlists_user_id_users", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_user_playlists"),
    )
    op.create_index("ix_user_playlists_user_id", "user_playlists", ["user_id"], unique=False)

    op.create_table(
        "user_playlist_songs",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("playlist_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("song_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("position", sa.Integer(), server_default="0", nullable=False),
        sa.Column("added_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.ForeignKeyConstraint(["playlist_id"], ["user_playlists.id"], name="fk_user_playlist_songs_playlist_id_user_playlists", ondelete="CASCADE"),
        sa.ForeignKeyConstraint(["song_id"], ["songs.id"], name="fk_user_playlist_songs_song_id_songs", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_user_playlist_songs"),
        sa.UniqueConstraint("playlist_id", "song_id", name="uq_user_playlist_songs_playlist_song"),
    )
    op.create_index("ix_user_playlist_songs_playlist_position", "user_playlist_songs", ["playlist_id", "position"], unique=False)

    op.create_table(
        "recommendation_interactions",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("song_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("category", sa.String(length=64), nullable=False),
        sa.Column("interaction_type", sa.String(length=24), nullable=False),
        sa.Column("algorithm_version", sa.String(length=32), server_default="rule_v1", nullable=False),
        sa.Column("metadata", postgresql.JSONB(astext_type=sa.Text()), server_default="{}", nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.CheckConstraint(
            "interaction_type IN ('impression', 'click', 'play', 'skip', 'like', 'dismiss')",
            name="ck_recommendation_interactions_valid_interaction_type",
        ),
        sa.ForeignKeyConstraint(["song_id"], ["songs.id"], name="fk_recommendation_interactions_song_id_songs", ondelete="CASCADE"),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], name="fk_recommendation_interactions_user_id_users", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name="pk_recommendation_interactions"),
    )
    op.create_index("ix_rec_interactions_user_created", "recommendation_interactions", ["user_id", "created_at"], unique=False)
    op.create_index("ix_rec_interactions_user_song", "recommendation_interactions", ["user_id", "song_id"], unique=False)


def downgrade() -> None:
    op.drop_table("recommendation_interactions")
    op.drop_table("user_playlist_songs")
    op.drop_table("user_playlists")
    op.drop_table("saved_playlists")
    op.drop_table("saved_artists")
    op.drop_table("saved_albums")
    op.drop_table("user_library")
    op.drop_table("playback_events")
    op.drop_table("listening_history")
    op.drop_table("search_history")
    op.drop_table("user_preferences")
    op.drop_table("songs")
    op.drop_table("users")
