"""jobs/spring_client.py — credential·callback 실패 유도 테스트 (respx).

responses는 requests 전용이라 httpx를 못 잡는다 — respx를 쓴다 (README §8b).
"""
import pytest
import respx
from httpx import Response

from jobs import spring_client
from jobs.config import job_settings

BASE = job_settings.spring_base_url


@pytest.fixture(autouse=True)
def fast_backoff(monkeypatch):
    monkeypatch.setattr(spring_client, "CALLBACK_BACKOFF_BASE", 0.01)


@respx.mock
async def test_fetch_credential_returns_pat():
    respx.post(f"{BASE}/internal/ai-review/jobs/j1/gitlab-credential").mock(
        return_value=Response(200, json={"pat": "glpat-test"})
    )
    assert await spring_client.fetch_credential("j1") == "glpat-test"


@respx.mock
async def test_fetch_credential_403_raises_credential_denied():
    respx.post(f"{BASE}/internal/ai-review/jobs/j2/gitlab-credential").mock(
        return_value=Response(403)
    )
    with pytest.raises(spring_client.CredentialDenied):
        await spring_client.fetch_credential("j2")


@respx.mock
async def test_fetch_credential_5xx_raises_for_retry():
    """일시 오류는 예외로 올라가 worker가 requeue한다 (CredentialDenied 아님)."""
    respx.post(f"{BASE}/internal/ai-review/jobs/j3/gitlab-credential").mock(
        return_value=Response(503)
    )
    with pytest.raises(Exception) as exc_info:
        await spring_client.fetch_credential("j3")
    assert not isinstance(exc_info.value, spring_client.CredentialDenied)


@respx.mock
async def test_callback_retries_500_then_succeeds():
    route = respx.post(f"{BASE}/internal/ai-review/callbacks").mock(
        side_effect=[Response(500), Response(500), Response(200)]
    )
    assert await spring_client.send_callback({"jobId": "j4"}) is True
    assert route.call_count == 3


@respx.mock
async def test_callback_gives_up_after_max_retries():
    route = respx.post(f"{BASE}/internal/ai-review/callbacks").mock(
        return_value=Response(500)
    )
    assert await spring_client.send_callback({"jobId": "j5"}) is False
    assert route.call_count == spring_client.CALLBACK_RETRIES


@respx.mock
async def test_callback_routes_by_job_type_jenkins():
    """jobType=JENKINS_FAILURE_ANALYSIS는 별도 경로로 간다 (guide §4).
    jobType별로 controller를 분리했으므로 URL이 달라야 한다."""
    jenkins_route = respx.post(f"{BASE}/internal/jenkins-analysis/callbacks").mock(
        return_value=Response(200)
    )
    mr_route = respx.post(f"{BASE}/internal/ai-review/callbacks").mock(
        return_value=Response(200)
    )
    assert await spring_client.send_callback(
        {"jobId": "j6", "jobType": "JENKINS_FAILURE_ANALYSIS"}) is True
    assert jenkins_route.call_count == 1
    assert mr_route.call_count == 0


@respx.mock
async def test_callback_unknown_job_type_falls_back_to_mr_review():
    """모르는 jobType은 안전하게 MR 경로로 — 잘못된 경로로 보내기보다 Spring이 거르게."""
    route = respx.post(f"{BASE}/internal/ai-review/callbacks").mock(
        return_value=Response(200)
    )
    assert await spring_client.send_callback(
        {"jobId": "j7", "jobType": "UNKNOWN_TYPE"}) is True
    assert route.call_count == 1
