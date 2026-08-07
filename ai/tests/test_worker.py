"""jobs/worker.py — 상태 전이·장애 처리 테스트 (실제 Postgres 테스트 스키마).

runner와 spring_client만 갈아끼우고 store·DB는 실물을 쓴다 —
검증 대상이 "DB에 남는 상태"이기 때문이다.
"""
import dataclasses
import uuid

import pytest

from jobs import db, spring_client, store, worker
from jobs.config import job_settings

TEST_SCHEMA = "ssagy_ai_test"
TEST_SETTINGS = dataclasses.replace(job_settings, db_schema=TEST_SCHEMA)


@pytest.fixture
async def pool(monkeypatch):
    import psycopg
    try:
        with psycopg.connect(TEST_SETTINGS.conninfo, connect_timeout=2) as conn:
            pass
    except Exception:
        pytest.skip("PostgreSQL DB에 연결할 수 없어 worker 테스트를 건너뜁니다.")

    p = await db.open_pool(TEST_SETTINGS.conninfo, TEST_SCHEMA)
    monkeypatch.setattr(db, "pool", p)  # worker가 보는 전역 풀을 테스트 풀로 교체
    async with p.connection() as conn:
        await conn.execute("TRUNCATE ai_job")
    yield p
    await p.close()


@pytest.fixture
def sent(monkeypatch):
    """spring_client를 성공 스텁으로 교체하고 보낸 callback을 수집한다."""
    sent_payloads = []

    async def fake_credential(job_id):
        return "pat-test"

    async def fake_callback(payload):
        sent_payloads.append(payload)
        return True

    monkeypatch.setattr(spring_client, "fetch_credential", fake_credential)
    monkeypatch.setattr(spring_client, "send_callback", fake_callback)
    return sent_payloads


def _set_run_result(monkeypatch, result: dict):
    async def fake_run(pat, **kwargs):
        return result
    monkeypatch.setattr(worker, "run_job", fake_run)


async def _insert_and_claim(pool) -> dict:
    job = dict(job_id=f"w-{uuid.uuid4()}", job_type="MR_REVIEW",
               workspace_id=1, target={"project_id": 17, "mr_iid": 42, "head_sha": "abc123"})
    await store.insert_job(pool, **job)
    return await store.claim_job(pool)


async def test_reviewed_becomes_done_and_callback_carries_result(pool, sent, monkeypatch):
    _set_run_result(monkeypatch, {"status": "reviewed", "markdown": "리뷰 본문", "data": {"k": 1}})
    claimed = await _insert_and_claim(pool)
    await worker._process_job(claimed)
    row = await store.get_job(pool, claimed["job_id"])
    assert row["status"] == "DONE"
    assert sent[0]["status"] == "DONE"
    assert sent[0]["result"] == {"markdown": "리뷰 본문", "data": {"k": 1}}


async def test_skipped_becomes_done_with_empty_markdown(pool, sent, monkeypatch):
    _set_run_result(monkeypatch, {"status": "skipped", "skip_reason": "no_files", "markdown": ""})
    claimed = await _insert_and_claim(pool)
    await worker._process_job(claimed)
    row = await store.get_job(pool, claimed["job_id"])
    assert row["status"] == "DONE" and row["skip_reason"] == "no_files"
    assert sent[0]["skipReason"] == "no_files"
    assert sent[0]["result"]["markdown"] == ""  # Spring은 빈 markdown이면 note를 쓰지 않는다


async def test_permanent_failure_becomes_failed_with_error_code(pool, sent, monkeypatch):
    _set_run_result(monkeypatch, {"status": "failed", "error_code": "CONTEXT_TOO_LONG",
                                  "retryable": False, "markdown": ""})
    claimed = await _insert_and_claim(pool)
    await worker._process_job(claimed)
    row = await store.get_job(pool, claimed["job_id"])
    assert row["status"] == "FAILED" and row["error_code"] == "CONTEXT_TOO_LONG"
    assert sent[0]["status"] == "FAILED" and sent[0]["errorCode"] == "CONTEXT_TOO_LONG"


async def test_retryable_failure_requeues_without_callback(pool, sent, monkeypatch):
    _set_run_result(monkeypatch, {"status": "failed", "error_code": "GITLAB_UNAVAILABLE",
                                  "retryable": True, "markdown": ""})
    claimed = await _insert_and_claim(pool)
    await worker._process_job(claimed)
    row = await store.get_job(pool, claimed["job_id"])
    assert row["status"] == "PENDING"  # GitLab 5xx → 재시도 (README §6)
    assert row["error_code"] == "GITLAB_UNAVAILABLE"
    assert sent == []  # 아직 결과가 없으므로 callback 없음


async def test_attempt_over_cap_becomes_failed(pool, sent, monkeypatch):
    claimed = await _insert_and_claim(pool)
    claimed["attempt"] = worker.MAX_ATTEMPTS + 1  # 상한 초과로 점유된 상황
    await worker._process_job(claimed)
    row = await store.get_job(pool, claimed["job_id"])
    assert row["status"] == "FAILED"
    assert sent[0]["status"] == "FAILED"


async def test_credential_denied_fails_without_retry(pool, sent, monkeypatch):
    async def denied(job_id):
        raise spring_client.CredentialDenied("403")
    monkeypatch.setattr(spring_client, "fetch_credential", denied)
    claimed = await _insert_and_claim(pool)
    await worker._process_job(claimed)
    row = await store.get_job(pool, claimed["job_id"])
    assert row["status"] == "FAILED" and row["error_code"] == "CREDENTIAL_DENIED"
    assert sent[0]["errorCode"] == "CREDENTIAL_DENIED"


async def test_credential_transient_error_requeues(pool, sent, monkeypatch):
    async def flaky(job_id):
        raise ConnectionError("spring down")
    monkeypatch.setattr(spring_client, "fetch_credential", flaky)
    claimed = await _insert_and_claim(pool)
    await worker._process_job(claimed)
    row = await store.get_job(pool, claimed["job_id"])
    assert row["status"] == "PENDING"
    assert sent == []


async def test_callback_failure_keeps_processing_for_reclaim(pool, monkeypatch):
    _set_run_result(monkeypatch, {"status": "reviewed", "markdown": "md", "data": {}})

    async def fake_credential(job_id):
        return "pat-test"

    async def failing_callback(payload):
        return False

    monkeypatch.setattr(spring_client, "fetch_credential", fake_credential)
    monkeypatch.setattr(spring_client, "send_callback", failing_callback)
    claimed = await _insert_and_claim(pool)
    await worker._process_job(claimed)
    row = await store.get_job(pool, claimed["job_id"])
    # 확정하지 않는다 — lease 만료 후 재점유로 다시 시도된다
    assert row["status"] == "PROCESSING"
    assert row["result"]["markdown"] == "md"  # 결과는 이미 저장돼 있다
