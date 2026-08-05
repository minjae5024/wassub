"""psycopg 커넥션 풀 관리와 스키마 초기화.

lifespan startup이 open_pool()을 부른 뒤 worker를 스폰한다.
schema.sql은 여기서 1회만 실행한다 — worker 2개가 각자 실행하면
CREATE TABLE IF NOT EXISTS라도 동시 실행 경합이 날 수 있다 (README §5).
"""
from pathlib import Path
from typing import Optional

from psycopg_pool import AsyncConnectionPool

from jobs.config import job_settings

# 앱 전역 풀. lifespan이 열고 닫는다. 테스트는 open_pool()로 자기 풀을 만든다.
pool: Optional[AsyncConnectionPool] = None

_SCHEMA_SQL = Path(__file__).parent / "schema.sql"


async def open_pool(conninfo: str = None, schema: str = None) -> AsyncConnectionPool:
    """풀을 열고 스키마·테이블을 1회 생성해 반환한다."""
    conninfo = conninfo or job_settings.conninfo
    schema = schema or job_settings.db_schema
    p = AsyncConnectionPool(conninfo, min_size=1, max_size=5, open=False)
    await p.open()
    async with p.connection() as conn:
        await conn.execute(f'CREATE SCHEMA IF NOT EXISTS "{schema}"')
        await conn.execute(_SCHEMA_SQL.read_text(encoding="utf-8"))
    return p


async def startup() -> AsyncConnectionPool:
    """앱 전역 풀 초기화 (lifespan startup 전용)."""
    global pool
    pool = await open_pool()
    return pool


async def shutdown() -> None:
    global pool
    if pool is not None:
        await pool.close()
        pool = None
