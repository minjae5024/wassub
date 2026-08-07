"""장수명 async worker 루프.

수신부와는 ai_job 테이블로만 통신한다 (docs/review/README.md §4.0).
lifespan이 worker_loop 태스크 2개를 스폰하고, 종료 시 cancel한다 —
취소되면 진행 중이던 job을 PENDING으로 되돌린다 (graceful shutdown).
"""
import asyncio
import logging

from jobs import db, spring_client, store
from jobs.runner import run_job

logger = logging.getLogger(__name__)

POLL_INTERVAL_SECONDS = 1.0
LEASE_SECONDS = 600
# 점유 횟수 상한. lease 회수·일시 오류 requeue로 attempt가 이 값을 넘으면 FAILED.
MAX_ATTEMPTS = 3


async def worker_loop(name: str) -> None:
    """1초 폴링으로 job을 점유해 처리하는 무한 루프. 취소될 때까지 돈다."""
    logger.info("%s 시작", name)
    while True:
        try:
            job = await store.claim_job(db.pool, lease_seconds=LEASE_SECONDS)
        except asyncio.CancelledError:
            raise
        except Exception:
            # DB 일시 오류로 worker가 죽으면 안 된다. 쉬었다 다시 폴링.
            logger.exception("%s: 점유 쿼리 실패", name)
            await asyncio.sleep(POLL_INTERVAL_SECONDS)
            continue

        if job is None:
            await asyncio.sleep(POLL_INTERVAL_SECONDS)
            continue

        try:
            await _process_job(job)
        except asyncio.CancelledError:
            # graceful shutdown: 진행 중 job을 되돌려 다른 worker/재기동이 줍게 한다.
            await store.requeue_job(db.pool, job["job_id"])
            logger.info("%s: 종료 신호 — job %s를 PENDING으로 되돌림", name, job["job_id"])
            raise
        except Exception:
            # 예상 못한 오류로 job이 PROCESSING인 채 버려지지 않게 되돌린다.
            logger.exception("%s: job %s 처리 중 예상 못한 오류", name, job["job_id"])
            await store.requeue_job(db.pool, job["job_id"])


async def _process_job(job: dict) -> None:
    job_id = job["job_id"]

    # 점유 상한 초과 — 더 시도하지 않고 실패를 확정해 Spring에 알린다.
    if job["attempt"] > MAX_ATTEMPTS:
        error_code = job["error_code"] or "UNKNOWN"
        await store.save_result(db.pool, job_id, error_code=error_code)
        await _finish(job_id, "FAILED")
        return

    # ⑦ credential — 점유 직후에만 조회. PAT 수명은 아래 try 블록으로 한정된다.
    try:
        pat = await spring_client.fetch_credential(job_id)
    except spring_client.CredentialDenied:
        await store.save_result(db.pool, job_id, error_code="CREDENTIAL_DENIED")
        await _finish(job_id, "FAILED")
        return
    except Exception:
        # Spring 일시 오류 — PENDING으로 되돌려 나중에 다시 (attempt는 다음 점유 때 증가).
        logger.warning("job %s: credential 조회 실패, requeue", job_id)
        await store.requeue_job(db.pool, job_id)
        return

    # ⑧ 리뷰 실행 (스레드 안에서 설정 주입 → GitLab 조회 → LLM). ⑨ PAT 폐기.
    try:
        result = await run_job(pat, job_type=job["job_type"], target=job["target"])
    finally:
        del pat  # 메모리 참조 제거 — PAT 수명은 여기서 끝난다

    # ⑩ 결과 저장 → ⑪ callback → ⑫ 확정
    status = result["status"]
    if status == "reviewed":
        await store.save_result(db.pool, job_id,
                                result={"markdown": result["markdown"], "data": result.get("data", {})})
        await _finish(job_id, "DONE")
    elif status == "skipped":
        # 실패가 아니다 — DONE + skip_reason. callback의 markdown은 빈 문자열.
        await store.save_result(db.pool, job_id, skip_reason=result["skip_reason"])
        await _finish(job_id, "DONE")
    else:  # failed
        await store.save_result(db.pool, job_id, error_code=result["error_code"])
        if result.get("retryable"):
            # GitLab 일시 오류 등 — 대개 LLM을 태우지 않았으므로 재시도가 싸다 (README §6).
            # 예외: PARSE_FAILED는 LLM 호출 뒤 출력이 깨진 경우라 재시도에 LLM 비용이
            # 든다. 그래도 재호출로 회복될 여지가 커서 retryable로 두고, 비용은
            # MAX_ATTEMPTS(3)로 제한한다.
            await store.requeue_job(db.pool, job_id)
        else:
            await _finish(job_id, "FAILED")


async def _finish(job_id: str, status: str) -> None:
    """callback을 보내고, 2xx면 최종 상태를 확정한다 (⑪→⑫).

    callback이 끝내 실패하면 PROCESSING인 채 남는다 — lease 만료 후 재점유되어
    다시 시도된다 (전달 유실 방지가 재실행 비용보다 우선).
    """
    row = await store.get_job(db.pool, job_id)
    payload = {
        "jobId": row["job_id"],
        "jobType": row["job_type"],
        # target은 job_type별 식별자(MR: projectId/mrIid/headSha, Jenkins: jobName/buildNumber).
        # Spring이 job_type에 따라 해석한다.
        "target": row["target"],
        "status": status,
        "skipReason": row["skip_reason"],
        "errorCode": row["error_code"],
        "result": row["result"] or {"markdown": "", "data": {}},
    }
    if await spring_client.send_callback(payload):
        await store.finalize_job(db.pool, job_id, status)
    else:
        logger.error("job %s: callback 전달 실패 — PROCESSING 유지, lease 만료 후 재시도", job_id)
