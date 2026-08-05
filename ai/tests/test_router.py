"""POST /internal/ai/jobs · GET /internal/ai/jobs/{jobId} — 멱등·인증·조회 테스트.

TestClient를 컨텍스트 매니저로 열어 lifespan(DB 풀 + worker)까지 함께 돈다.
DB는 테스트 스키마(ssagy_ai_test)를 쓴다.
"""
import dataclasses
import uuid
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

import core.security as security
import jobs.db as jobs_db

TEST_SCHEMA = "ssagy_ai_test"
KEY = "test-internal-key"


@pytest.fixture
def client(monkeypatch):
    import psycopg
    try:
        with psycopg.connect(jobs_db.job_settings.conninfo, connect_timeout=2) as conn:
            pass
    except Exception:
        pytest.skip("PostgreSQL DB에 연결할 수 없어 통합 테스트를 건너뜁니다.")

    monkeypatch.setattr(
        jobs_db, "job_settings",
        dataclasses.replace(jobs_db.job_settings, db_schema=TEST_SCHEMA),
    )
    monkeypatch.setattr(security, "settings", SimpleNamespace(internal_api_key=KEY))
    import main
    with TestClient(main.app) as c:
        yield c


def _body(job_id: str) -> dict:
    return {"jobId": job_id, "jobType": "MR_REVIEW", "workspaceId": 5,
            "target": {"projectId": 17, "mrIid": 42, "headSha": "abc123"}}


def test_same_job_id_20_times_returns_202_and_one_row(client):
    job_id = f"idem-{uuid.uuid4()}"
    codes = [
        client.post("/internal/ai/jobs", json=_body(job_id),
                    headers={"X-Internal-Api-Key": KEY}).status_code
        for _ in range(20)
    ]
    assert codes == [202] * 20
    # TestClient는 동기 컨텍스트이므로 행 수 확인은 별도 동기 커넥션으로 한다.
    import psycopg
    with psycopg.connect(jobs_db.job_settings.conninfo) as conn:
        n = conn.execute("SELECT count(*) FROM ai_job WHERE job_id = %s", (job_id,)).fetchone()[0]
    assert n == 1


def test_wrong_internal_api_key_returns_401(client):
    r = client.post("/internal/ai/jobs", json=_body("x"),
                    headers={"X-Internal-Api-Key": "wrong"})
    assert r.status_code == 401
    r = client.get("/internal/ai/jobs/x", headers={"X-Internal-Api-Key": "wrong"})
    assert r.status_code == 401


def test_invalid_payload_returns_422(client):
    r = client.post("/internal/ai/jobs", json={"jobId": "x"},
                    headers={"X-Internal-Api-Key": KEY})
    assert r.status_code == 422


def test_get_status_reflects_job(client):
    job_id = f"get-{uuid.uuid4()}"
    client.post("/internal/ai/jobs", json=_body(job_id), headers={"X-Internal-Api-Key": KEY})
    r = client.get(f"/internal/ai/jobs/{job_id}", headers={"X-Internal-Api-Key": KEY})
    assert r.status_code == 200
    body = r.json()
    assert body["jobId"] == job_id
    # worker가 이미 점유했을 수 있으므로 둘 다 허용 (처리 결과는 E2E에서 검증)
    assert body["status"] in {"PENDING", "PROCESSING"}
    assert "result" not in body  # 상태 조회는 결과 본문을 반환하지 않는다


def test_get_unknown_job_returns_404(client):
    r = client.get(f"/internal/ai/jobs/none-{uuid.uuid4()}", headers={"X-Internal-Api-Key": KEY})
    assert r.status_code == 404
