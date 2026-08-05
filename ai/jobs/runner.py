"""pr_agent 실행 경계 + job_type별 executor 라우팅.

설정 컨텍스트 주입과 to_thread 처리가 이 파일에 갇히고,
worker는 `await run_job(...)`만 안다 (docs/review/README.md §4.1).

job_type → executor 매핑이 한 곳에 모여 있다. 새 작업 타입(Jenkins 분석 등)은
_EXECUTORS에 executor를 한 줄 추가하면 worker·run_job 공통 뼈대를 건드리지 않는다.
"""
import asyncio

from pr_agent.agent.agent import AiAgent
from pr_agent.log import get_logger
from pr_agent.tools.pr_reviewer import classify_review_exception

# job 하나가 worker를 무한정 점유하지 못하게 하는 전체 타임아웃 (README §9 장애).
# lease(10분)보다 짧아야 lease 연장 없이도 점유가 유효한 동안 작업이 끝난다.
JOB_TIMEOUT_SECONDS = 300


def _run_review_sync(pat: str, target: dict) -> dict:
    """MR 리뷰 executor. target에서 MR 식별자를 꺼내 AiAgent로 넘긴다.

    python-gitlab이 동기라 이벤트 루프를 막으므로 리뷰 실행 전체를 스레드로
    밀어내고(README 4.4), 그 안에서 자체 이벤트 루프(asyncio.run)를 돌린다.
    PAT는 인자로 직접 넘긴다 — 설정 컨텍스트/전역 설정에 넣지 않는다.
    """
    project_id = target.get("project_id") or target.get("projectId")
    mr_iid = target.get("mr_iid") or target.get("mrIid")
    if project_id is None or mr_iid is None:
        raise KeyError(f"target에 project_id(projectId) 또는 mr_iid(mrIid)가 없습니다: {target}")
    return asyncio.run(AiAgent().handle_request((project_id, mr_iid), "review", pat=pat))


def _run_jenkins_sync(pat: str, target: dict) -> dict:
    """JENKINS_FAILURE_ANALYSIS executor."""
    from features.jenkins_analysis import analyze_jenkins_log_sync
    return analyze_jenkins_log_sync(target)


# job_type → executor 매핑. 새 작업 타입은 executor를 만들어 여기에 추가한다.
# executor 규약: (pat: str, target: dict) -> dict (pr_reviewer.run() 결과 계약).
_EXECUTORS = {
    "MR_REVIEW": _run_review_sync,
    "JENKINS_FAILURE_ANALYSIS": _run_jenkins_sync,
}


async def run_job(pat: str, *, job_type: str, target: dict) -> dict:
    """job 하나를 실행해 결과 계약 dict를 반환한다. 예외를 밖으로 던지지 않는다.

    공통 뼈대: job_type으로 executor를 찾고, 스레드에서 실행하며, 타임아웃과
    예외를 정규화된 error_code로 변환한다. executor별 특성(target 해석 등)은
    각 executor 안에 갇힌다 — worker와 run_job은 job_type별 차이를 모른다.

    반환: {"status": "reviewed"|"skipped"|"failed", ...} (pr_reviewer.run() 계약).
    """
    executor = _EXECUTORS.get(job_type)
    if executor is None:
        get_logger().error(f"Unknown job_type: {job_type}")
        return {"status": "failed", "error_code": "UNKNOWN_JOB_TYPE",
                "retryable": False, "markdown": ""}

    try:
        return await asyncio.wait_for(
            asyncio.to_thread(executor, pat, target),
            timeout=JOB_TIMEOUT_SECONDS,
        )
    except asyncio.TimeoutError:
        # ponytail: to_thread는 취소해도 스레드가 즉시 죽지 않는다. worker는 다음
        # job으로 넘어가고 스레드는 백그라운드에서 끝나게 둔다. 문제가 되면 프로세스
        # 재기동 또는 스레드 협조적 취소 도입이 업그레이드 경로.
        get_logger().error(f"Job timed out after {JOB_TIMEOUT_SECONDS}s")
        return {"status": "failed", "error_code": "LLM_TIMEOUT", "retryable": False, "markdown": ""}
    except Exception as e:
        error_code, retryable = classify_review_exception(e)
        get_logger().error(f"Job failed before review loop: {e} (error_code={error_code})")
        return {"status": "failed", "error_code": error_code, "retryable": retryable, "markdown": ""}
