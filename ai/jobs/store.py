"""ai_job CRUD. SQL은 이 파일에만 둔다 (worker 없이 점유 경합을 테스트하기 위함).

모든 함수는 짧은 단일 문장/트랜잭션으로 끝난다. 외부 호출(GitLab·LLM·Spring)은
전부 트랜잭션 밖에서 일어난다 (README §4.0 규칙 2).
"""
from typing import Any, Optional

from psycopg.rows import dict_row
from psycopg.types.json import Jsonb
from psycopg_pool import AsyncConnectionPool


async def insert_job(pool: AsyncConnectionPool, *, job_id: str, job_type: str,
                     workspace_id: int, target: dict) -> None:
    """접수. 같은 job_id 재전송은 ON CONFLICT로 무시한다 (멱등).

    target은 작업별 식별자 dict다 (MR_REVIEW면 projectId/mrIid/headSha).
    psycopg가 Jsonb로 직렬화한다 (result 컬럼과 동일 패턴).
    """
    async with pool.connection() as conn:
        await conn.execute(
            "INSERT INTO ai_job (job_id, job_type, workspace_id, target, status)"
            " VALUES (%s, %s, %s, %s, 'PENDING')"
            " ON CONFLICT (job_id) DO NOTHING",
            (job_id, job_type, workspace_id, Jsonb(target)),
        )


async def get_job(pool: AsyncConnectionPool, job_id: str) -> Optional[dict]:
    async with pool.connection() as conn:
        conn.row_factory = dict_row
        cur = await conn.execute("SELECT * FROM ai_job WHERE job_id = %s", (job_id,))
        return await cur.fetchone()


# 점유 SQL (⑥). 테스트가 커넥션 수준에서 SKIP LOCKED 경합을 검증할 수 있게 상수로 둔다.
CLAIM_SQL = """
    WITH candidate AS (
        SELECT job_id FROM ai_job
        WHERE status = 'PENDING'
           OR (status = 'PROCESSING' AND lease_until < now())
        ORDER BY created_at
        FOR UPDATE SKIP LOCKED
        LIMIT 1
    )
    UPDATE ai_job j
       SET status = 'PROCESSING',
           lease_until = now() + %s * interval '1 second',
           attempt = attempt + 1,
           updated_at = now()
      FROM candidate c
     WHERE j.job_id = c.job_id
    RETURNING j.*
"""


async def claim_job(pool: AsyncConnectionPool, *, lease_seconds: int = 600) -> Optional[dict]:
    """점유 (⑥). PENDING 또는 lease가 만료된 PROCESSING 한 건을 원자적으로 가져온다.

    FOR UPDATE SKIP LOCKED: 다른 worker가 잠근 행은 기다리지 않고 건너뛴다.
    단일 문장이므로 커밋과 함께 트랜잭션이 즉시 끝난다 — 리뷰 내내 잠그지 않는다.
    """
    async with pool.connection() as conn:
        conn.row_factory = dict_row
        cur = await conn.execute(CLAIM_SQL, (lease_seconds,))
        return await cur.fetchone()


async def save_result(pool: AsyncConnectionPool, job_id: str, *,
                      result: Optional[dict[str, Any]] = None,
                      skip_reason: Optional[str] = None,
                      error_code: Optional[str] = None) -> None:
    """결과 저장 (⑩). 상태는 아직 PROCESSING — callback 성공 후 finalize가 확정한다."""
    async with pool.connection() as conn:
        await conn.execute(
            "UPDATE ai_job SET result = %s, skip_reason = %s, error_code = %s, updated_at = now()"
            " WHERE job_id = %s",
            (Jsonb(result) if result is not None else None, skip_reason, error_code, job_id),
        )


async def finalize_job(pool: AsyncConnectionPool, job_id: str, status: str) -> None:
    """최종 상태 확정 (⑫). callback이 2xx를 받은 뒤에만 부른다."""
    async with pool.connection() as conn:
        await conn.execute(
            "UPDATE ai_job SET status = %s, lease_until = NULL, updated_at = now()"
            " WHERE job_id = %s",
            (status, job_id),
        )


async def requeue_job(pool: AsyncConnectionPool, job_id: str) -> None:
    """일시 오류·graceful shutdown 시 PENDING으로 되돌린다 (attempt는 유지)."""
    async with pool.connection() as conn:
        await conn.execute(
            "UPDATE ai_job SET status = 'PENDING', lease_until = NULL, updated_at = now()"
            " WHERE job_id = %s AND status = 'PROCESSING'",
            (job_id,),
        )
