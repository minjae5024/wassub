"""PAT 격리·병렬성·타임아웃 검증 (README §4.3·4.4·§9 장애).

PAT가 이제 함수 인자로만 흐르므로(worker → runner → AiAgent → PRReviewer →
GitLabProvider), "A팀 PAT로 B팀 MR을 리뷰하는 사고"는 구조적으로 불가능하다 —
PAT는 스레드 로컬 인자이고 전역 상태에 결코 들어가지 않는다. 이 테스트는 그 사실을
회귀로 묶어둔다: 누군가 실수로 PAT를 전역 설정에 넣거나 starlette_context를
도로 끌어오면 바로 실패한다.

1. 두 스레드가 서로 다른 pat로 run_job을 돌려도 pat가 섞이지 않는다.
2. get_settings()의 전역 폴백에 PAT가 남지 않는다 (PAT는 전역에 안 넣음).
3. run_job이 이벤트 루프를 막지 않고 2건이 실제로 병렬 실행된다.
4. job 하나가 worker를 무한정 점유하지 않는다 (타임아웃).
"""
import asyncio
import time

import jobs.runner as runner
from pr_agent.config_loader import get_settings


def _capture_pat(pat: str, results: list, *, capture_at: float = 0.01) -> None:
    """run_job의 executor 흉내. pat(스레드 인자)를 기록한다.

    pat가 전역이나 컨텍스트로 새면 다른 스레드의 pat가 results에 섞여 들어온다.
    인자로만 흐르면 각 스레드가 자기 pat만 기록한다.
    """
    time.sleep(capture_at)  # 경합 유도: 두 스레드가 겹치게
    results.append(pat)


async def test_two_threads_do_not_mix_pats(monkeypatch):
    """서로 다른 PAT 2건 동시 실행 → 각 스레드가 자기 PAT만 본다 (PAT 격지의 본질)."""
    seen_a, seen_b = [], []

    def exec_a(pat, target):
        _capture_pat(pat, seen_a)

    def exec_b(pat, target):
        _capture_pat(pat, seen_b)

    # _EXECUTORS를 두 executor로 교체해 같은 job_type이라도 pat가 스레드별로 분리됨을 보인다.
    monkeypatch.setattr(runner, "_EXECUTORS", {"MR_REVIEW": exec_a, "MR_REVIEW_B": exec_b})

    target = {"project_id": 1, "mr_iid": 1, "head_sha": "x"}
    await asyncio.gather(
        runner.run_job("pat-team-A", job_type="MR_REVIEW", target=target),
        runner.run_job("pat-team-B", job_type="MR_REVIEW_B", target=target),
    )
    assert seen_a == ["pat-team-A"]
    assert seen_b == ["pat-team-B"]


async def test_global_settings_have_no_pat():
    """get_settings()의 전역 설정에 PAT가 없다 — PAT는 인자로만 흐른다."""
    # PAT 인자로 run_job을 불러도 전역 설정은 오염되지 않는다.
    target = {"project_id": 1, "mr_iid": 1, "head_sha": "x"}

    def noop(pat, target):
        return {"status": "skipped", "skip_reason": "no_files", "markdown": ""}

    import jobs.runner as r
    orig = dict(r._EXECUTORS)
    r._EXECUTORS["MR_REVIEW"] = noop
    try:
        await r.run_job("should-not-leak-anywhere", job_type="MR_REVIEW", target=target)
    finally:
        r._EXECUTORS = orig

    assert get_settings().get("GITLAB.PERSONAL_ACCESS_TOKEN", None) in (None, "")


async def test_run_job_runs_parallel_and_keeps_loop_alive(monkeypatch):
    """README 4.4 재현 실험의 회귀 테스트: 병렬 실행 + 이벤트 루프 생존."""
    def fake_sync(pat, target):
        time.sleep(1.0)  # 동기 GitLab 호출 흉내
        return {"status": "skipped", "skip_reason": "no_files", "markdown": ""}

    monkeypatch.setattr(runner, "_EXECUTORS", {"MR_REVIEW": fake_sync})

    ticks = []

    async def ticker():
        for _ in range(8):
            ticks.append(time.monotonic())
            await asyncio.sleep(0.15)

    start = time.monotonic()
    target1 = {"project_id": 1, "mr_iid": 1, "head_sha": "x"}
    target2 = {"project_id": 1, "mr_iid": 2, "head_sha": "x"}
    (r1, r2), _ = await asyncio.gather(
        asyncio.gather(
            runner.run_job("pat", job_type="MR_REVIEW", target=target1),
            runner.run_job("pat", job_type="MR_REVIEW", target=target2),
        ),
        ticker(),
    )
    elapsed = time.monotonic() - start
    assert r1["status"] == "skipped" and r2["status"] == "skipped"
    assert elapsed < 1.8, f"2건이 직렬 실행됨 (elapsed={elapsed:.2f}s)"  # 직렬이면 >= 2.0
    gaps = [b - a for a, b in zip(ticks, ticks[1:])]
    assert max(gaps) < 0.5, f"이벤트 루프가 막혔었다 (max gap={max(gaps):.2f}s)"


async def test_run_job_times_out_with_llm_timeout_code(monkeypatch):
    """job 하나가 worker를 무한정 점유하지 않는다 (README §9 장애)."""
    monkeypatch.setattr(runner, "JOB_TIMEOUT_SECONDS", 0.2)

    def slow_sync(pat, target):
        time.sleep(1.0)
        return {"status": "reviewed", "markdown": "", "data": {}}

    monkeypatch.setattr(runner, "_EXECUTORS", {"MR_REVIEW": slow_sync})
    target = {"project_id": 1, "mr_iid": 1, "head_sha": "x"}
    r = await runner.run_job("pat", job_type="MR_REVIEW", target=target)
    assert r["status"] == "failed"
    assert r["error_code"] == "LLM_TIMEOUT" and r["retryable"] is False


async def test_unknown_job_type_fails_without_retry():
    """등록되지 않은 job_type은 UNKNOWN_JOB_TYPE 영구 실패 (executor 라우팅 검증)."""
    target = {"project_id": 1, "mr_iid": 1, "head_sha": "x"}
    r = await runner.run_job("pat", job_type="NOPE_NOT_REGISTERED", target=target)
    assert r["status"] == "failed"
    assert r["error_code"] == "UNKNOWN_JOB_TYPE" and r["retryable"] is False


async def test_jenkins_failure_analysis_executor_routing(monkeypatch):
    """JENKINS_FAILURE_ANALYSIS job_type이 _run_jenkins_sync로 올바르게 라우팅된다."""
    mock_result = {
        "status": "reviewed",
        "markdown": "## 🚨 Jenkins 빌드 실패 원인 분석",
        "data": {"summary": "NullPointer Exception"},
    }

    def fake_jenkins_sync(pat, target):
        return mock_result

    monkeypatch.setitem(runner._EXECUTORS, "JENKINS_FAILURE_ANALYSIS", fake_jenkins_sync)

    target = {"jobName": "be-ci", "buildNumber": 123, "logSnippet": "NPE"}
    result = await runner.run_job("fake-pat", job_type="JENKINS_FAILURE_ANALYSIS", target=target)
    assert result["status"] == "reviewed"
    assert result["markdown"] == mock_result["markdown"]

