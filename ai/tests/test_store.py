"""jobs/store.py — 점유 경합·멱등·lease 회수 테스트.

FOR UPDATE SKIP LOCKED는 PostgreSQL 전용이므로 실제 Postgres에 붙는다
(backend/compose.yml의 sixmen-postgres). dev 데이터와 격리하기 위해
별도 스키마(ssagy_ai_test)를 쓴다.
"""
import asyncio
import dataclasses
import uuid

import pytest
from psycopg.rows import dict_row

from jobs import db, store
from jobs.config import job_settings

TEST_SCHEMA = "ssagy_ai_test"
TEST_SETTINGS = dataclasses.replace(job_settings, db_schema=TEST_SCHEMA)


@pytest.fixture
async def pool():
    import psycopg
    try:
        with psycopg.connect(TEST_SETTINGS.conninfo, connect_timeout=2) as conn:
            pass
    except Exception:
        pytest.skip("PostgreSQL DB에 연결할 수 없어 DB store 테스트를 건너뜁니다.")

    p = await db.open_pool(TEST_SETTINGS.conninfo, TEST_SCHEMA)
    async with p.connection() as conn:
        await conn.execute("TRUNCATE ai_job")
    yield p
    await p.close()


def _job(i: int = 0) -> dict:
    return dict(job_id=f"t-{uuid.uuid4()}", job_type="MR_REVIEW",
                workspace_id=1, target={"project_id": 17, "mr_iid": i, "head_sha": "abc123"})


async def _count(pool) -> int:
    async with pool.connection() as conn:
        cur = await conn.execute("SELECT count(*) FROM ai_job")
        return (await cur.fetchone())[0]


async def test_insert_same_job_id_is_idempotent(pool):
    job = _job()
    await store.insert_job(pool, **job)
    await store.insert_job(pool, **job)  # 재전송
    assert await _count(pool) == 1
    row = await store.get_job(pool, job["job_id"])
    assert row["status"] == "PENDING" and row["attempt"] == 0


async def test_two_claimers_skip_locked_no_dup_no_block(pool):
    """한 트랜잭션이 잠근 행을 다른 커넥션이 기다리지 않고 건너뛴다."""
    jobs = [_job(i) for i in range(2)]
    for j in jobs:
        await store.insert_job(pool, **j)

    async with pool.connection() as c1, pool.connection() as c2:
        c1.row_factory = dict_row
        c2.row_factory = dict_row
        async with c1.transaction():
            r1 = await (await c1.execute(store.CLAIM_SQL, (600,))).fetchone()
            # c1이 커밋하기 전 — c2는 SKIP LOCKED로 다른 행을 즉시 가져와야 한다.
            r2 = await asyncio.wait_for(
                (await c2.execute(store.CLAIM_SQL, (600,))).fetchone(), timeout=3
            )
    assert r1 is not None and r2 is not None
    assert r1["job_id"] != r2["job_id"]


async def test_five_jobs_claimed_exactly_once(pool):
    for i in range(5):
        await store.insert_job(pool, **_job(i))
    claimed = await asyncio.gather(*[store.claim_job(pool) for _ in range(8)])
    got = [c for c in claimed if c is not None]
    assert len(got) == 5  # 6번째부터는 None
    assert len({c["job_id"] for c in got}) == 5  # 중복 점유 없음
    assert all(c["status"] == "PROCESSING" and c["attempt"] == 1 for c in got)


async def test_expired_lease_is_reclaimed(pool):
    job = _job()
    await store.insert_job(pool, **job)
    first = await store.claim_job(pool, lease_seconds=-1)  # 즉시 만료된 lease
    assert first["attempt"] == 1
    second = await store.claim_job(pool)  # 죽은 worker의 job을 회수
    assert second is not None and second["job_id"] == job["job_id"]
    assert second["attempt"] == 2


async def test_requeue_returns_to_pending(pool):
    job = _job()
    await store.insert_job(pool, **job)
    claimed = await store.claim_job(pool)
    await store.requeue_job(pool, claimed["job_id"])
    row = await store.get_job(pool, job["job_id"])
    assert row["status"] == "PENDING" and row["lease_until"] is None
    assert row["attempt"] == 1  # attempt는 유지


async def test_save_result_and_finalize(pool):
    job = _job()
    await store.insert_job(pool, **job)
    claimed = await store.claim_job(pool)
    await store.save_result(pool, claimed["job_id"], result={"markdown": "리뷰", "data": {}})
    row = await store.get_job(pool, job["job_id"])
    assert row["status"] == "PROCESSING"  # callback 전에는 확정하지 않는다
    await store.finalize_job(pool, claimed["job_id"], "DONE")
    row = await store.get_job(pool, job["job_id"])
    assert row["status"] == "DONE" and row["result"]["markdown"] == "리뷰"
    assert row["lease_until"] is None
