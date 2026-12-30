import uuid
from datetime import datetime, timedelta, timezone

import pytest
from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import AuthenticationError, ServiceUnavailableError
from app.models.user import User


@pytest.mark.asyncio
async def test_valid_firebase_token_registers_new_user_with_uuid(
    client: AsyncClient, mock_firebase, db_session: AsyncSession
):
    mock_firebase.register_token(
        "tok_valid_1",
        uid="fb-uid-001",
        email="alice@example.com",
        display_name="Alice",
        profile_image="https://example.com/alice.jpg",
    )

    resp = await client.post("/api/v1/auth/firebase", json={"id_token": "tok_valid_1"})
    assert resp.status_code == 200
    body = resp.json()
    assert body["authenticated"] is True
    assert body["is_new_user"] is True
    assert body["onboarding_required"] is True
    assert body["auth_provider"] == "firebase"
    assert body["sign_in_provider"] == "google.com"

    user_uuid = uuid.UUID(body["user"]["id"])
    assert body["user"]["firebase_uid"] == "fb-uid-001"
    assert body["user"]["email"] == "alice@example.com"
    assert str(user_uuid) != "fb-uid-001"

    # Existing user login reuses same UUID & does not duplicate firebase_uid
    resp2 = await client.post(
        "/api/v1/auth/firebase",
        headers={"Authorization": "Bearer tok_valid_1"},
    )
    assert resp2.status_code == 200
    body2 = resp2.json()
    assert body2["is_new_user"] is False
    assert body2["user"]["id"] == body["user"]["id"]

    rows = (await db_session.execute(select(User).where(User.firebase_uid == "fb-uid-001"))).scalars().all()
    assert len(rows) == 1


@pytest.mark.asyncio
async def test_rejects_extra_identity_fields_in_body(client: AsyncClient, mock_firebase):
    mock_firebase.register_token("tok_ok", uid="fb-uid-extra", email="real@example.com")
    resp = await client.post(
        "/api/v1/auth/firebase",
        json={"id_token": "tok_ok", "email": "spoofed@evil.com"},
    )
    assert resp.status_code == 422


@pytest.mark.asyncio
async def test_invalid_expired_wrong_project_revoked_tokens(client: AsyncClient, mock_firebase):
    # Invalid / unknown token
    r_invalid = await client.post("/api/v1/auth/firebase", json={"id_token": "totally_fake"})
    assert r_invalid.status_code == 401
    assert r_invalid.json()["error"]["code"] == "token_invalid"

    # Missing token
    r_missing = await client.get("/api/v1/auth/me")
    assert r_missing.status_code == 401
    assert r_missing.json()["error"]["code"] == "token_missing"

    # Expired token
    mock_firebase.register_token(
        "tok_expired",
        uid="fb-exp",
        expires_at=datetime.now(timezone.utc) - timedelta(minutes=5),
    )
    r_exp = await client.post("/api/v1/auth/firebase", json={"id_token": "tok_expired"})
    assert r_exp.status_code == 401
    assert r_exp.json()["error"]["code"] == "token_expired"

    # Wrong Firebase project
    mock_firebase.register_token("tok_wrong_proj", uid="fb-proj", project_id="other-firebase-project")
    r_proj = await client.post("/api/v1/auth/firebase", json={"id_token": "tok_wrong_proj"})
    assert r_proj.status_code == 401
    assert r_proj.json()["error"]["code"] == "token_wrong_project"

    # Revoked token
    mock_firebase.register_token("tok_revoked", uid="fb-rev")
    mock_firebase.revoked_uids.append("fb-rev")
    r_rev = await client.post("/api/v1/auth/firebase", json={"id_token": "tok_revoked"})
    assert r_rev.status_code == 401
    assert r_rev.json()["error"]["code"] == "token_revoked"


@pytest.mark.asyncio
async def test_disabled_user_is_blocked(client: AsyncClient, mock_firebase, db_session: AsyncSession):
    mock_firebase.register_token("tok_user_dis", uid="fb-dis-1", email="dis@example.com")
    reg = await client.post("/api/v1/auth/firebase", json={"id_token": "tok_user_dis"})
    assert reg.status_code == 200
    uid = uuid.UUID(reg.json()["user"]["id"])

    user = (await db_session.execute(select(User).where(User.id == uid))).scalar_one()
    user.is_active = False
    await db_session.commit()

    r_login = await client.post("/api/v1/auth/firebase", json={"id_token": "tok_user_dis"})
    assert r_login.status_code == 401
    assert r_login.json()["error"]["code"] == "user_disabled"

    r_me = await client.get("/api/v1/auth/me", headers={"Authorization": "Bearer tok_user_dis"})
    assert r_me.status_code == 401


@pytest.mark.asyncio
async def test_unconfigured_firebase_fails_closed_with_503(client: AsyncClient, mock_firebase):
    mock_firebase.register_error(
        "tok_no_creds",
        ServiceUnavailableError("Firebase authentication is not configured.", error_code="firebase_not_configured"),
    )
    resp = await client.post("/api/v1/auth/firebase", json={"id_token": "tok_no_creds"})
    assert resp.status_code == 503
    assert resp.json()["error"]["code"] == "firebase_not_configured"


@pytest.mark.asyncio
async def test_logout_revokes_and_cuts_off_prior_token(client: AsyncClient, mock_firebase):
    old_iat = datetime.now(timezone.utc) - timedelta(seconds=30)
    mock_firebase.register_token("tok_old", uid="fb-logout-1", email="lo@example.com", issued_at=old_iat)
    reg = await client.post("/api/v1/auth/firebase", json={"id_token": "tok_old"})
    assert reg.status_code == 200

    lo = await client.post("/api/v1/auth/logout", headers={"Authorization": "Bearer tok_old"})
    assert lo.status_code == 200
    assert lo.json()["logged_out"] is True
    assert lo.json()["firebase_tokens_revoked"] is True
    assert "fb-logout-1" in mock_firebase.revoked_uids

    # Old token issued before logout is rejected
    me_old = await client.get("/api/v1/auth/me", headers={"Authorization": "Bearer tok_old"})
    assert me_old.status_code == 401

    # Fresh token issued after logout works (simulate re-auth clearing revocation)
    mock_firebase.revoked_uids.clear()
    mock_firebase.register_token(
        "tok_fresh",
        uid="fb-logout-1",
        email="lo@example.com",
        issued_at=datetime.now(timezone.utc) + timedelta(seconds=2),
    )
    me_fresh = await client.get("/api/v1/auth/me", headers={"Authorization": "Bearer tok_fresh"})
    assert me_fresh.status_code == 200


@pytest.mark.asyncio
async def test_account_deletion_removes_user_and_firebase_record(
    client: AsyncClient, mock_firebase, db_session: AsyncSession
):
    mock_firebase.register_token("tok_del", uid="fb-del-1", email="del@example.com")
    reg = await client.post("/api/v1/auth/firebase", json={"id_token": "tok_del"})
    user_id = uuid.UUID(reg.json()["user"]["id"])

    del_resp = await client.delete("/api/v1/auth/account", headers={"Authorization": "Bearer tok_del"})
    assert del_resp.status_code == 200
    assert del_resp.json()["deleted"] is True
    assert del_resp.json()["firebase_user_deleted"] is True
    assert "fb-del-1" in mock_firebase.deleted_uids

    found = (await db_session.execute(select(User).where(User.id == user_id))).scalar_one_or_none()
    assert found is None
