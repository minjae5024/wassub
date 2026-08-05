"""앱 생명주기(lifespan).

startup 순서 (docs/review/README.md §5 스키마 생성 시점):
  1. 커넥션 풀 생성 + schema.sql 1회 실행 (db.startup)
  2. worker 2개 스폰
shutdown:
  1. worker cancel — 진행 중 job은 worker가 PENDING으로 되돌린다 (graceful)
  2. 풀 정리 (worker의 requeue가 끝난 "뒤"에 닫아야 한다)
"""
import asyncio
import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI

from jobs import db
from jobs.worker import worker_loop

logger = logging.getLogger(__name__)

WORKER_COUNT = 2


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info("ai 서비스 시작")
    await db.startup()
    workers = [
        asyncio.create_task(worker_loop(f"worker-{i}"), name=f"worker-{i}")
        for i in range(1, WORKER_COUNT + 1)
    ]
    yield
    for t in workers:
        t.cancel()
    await asyncio.gather(*workers, return_exceptions=True)
    await db.shutdown()
    logger.info("ai 서비스 종료")
