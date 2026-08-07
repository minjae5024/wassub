"""Spring 호출 (credential 조회 ② + callback 전송 ③)을 한 곳에 모은다.

테스트에서 respx로 갈아끼우는 지점이다 (docs/review/README.md §4.1).
PAT는 반환값으로만 전달하고 로그·DB에 남기지 않는다.
"""
import asyncio

import httpx

from jobs.config import job_settings

REQUEST_TIMEOUT = 10.0
# callback 재시도: 결과는 이미 DB에 있고 전달만 실패한 것이므로 backoff로 반복한다.
# 전부 실패하면 False — job은 PROCESSING인 채 남고 lease 만료 후 재점유된다.
CALLBACK_RETRIES = 5
CALLBACK_BACKOFF_BASE = 1.0  # 1, 2, 4, 8초

# job_type → Spring callback 경로. 새 작업 타입은 여기 한 줄 추가하면 끝 —
# worker_loop·run_job·runner 공통 뼈대는 job_type을 모른다.
# MR은 GitLab note + ai.review.completed SSE, Jenkins는 별도 후처리(Mattermost 등)라
# controller를 도메인별로 분리했다 (docs/review/jenkins_integration_guide.md §3·§5).
_CALLBACK_PATHS = {
    "MR_REVIEW": "/internal/ai-review/callbacks",
    "JENKINS_FAILURE_ANALYSIS": "/internal/jenkins-analysis/callbacks",
}


class CredentialDenied(Exception):
    """Spring이 401/403으로 발급을 거부 — 재시도 없이 FAILED (README §6)."""


def _headers() -> dict:
    return {"X-Internal-Api-Key": job_settings.internal_ai_api_key}


async def fetch_credential(job_id: str) -> str:
    """점유 직후에만 호출한다. 일시 오류는 그대로 예외를 올린다 (worker가 requeue)."""
    url = f"{job_settings.spring_base_url}/internal/ai-review/jobs/{job_id}/gitlab-credential"
    async with httpx.AsyncClient() as client:
        resp = await client.post(url, headers=_headers(), timeout=REQUEST_TIMEOUT)
    if resp.status_code in (401, 403):
        raise CredentialDenied(f"credential denied for job {job_id}: {resp.status_code}")
    resp.raise_for_status()
    return resp.json()["pat"]


async def send_callback(payload: dict) -> bool:
    """2xx를 받을 때까지 backoff 재시도. 성공 여부를 반환한다.

    payload의 jobType으로 callback 경로를 고른다 (docs/review/jenkins_integration_guide.md §4).
    알 수 없는 jobType은 안전하게 MR 리뷰 경로로 — 잘못 보내기보다 Spring이 404로 거르게.
    """
    path = _CALLBACK_PATHS.get(payload.get("jobType"), "/internal/ai-review/callbacks")
    url = f"{job_settings.spring_base_url}{path}"
    for i in range(CALLBACK_RETRIES):
        try:
            async with httpx.AsyncClient() as client:
                resp = await client.post(url, json=payload, headers=_headers(), timeout=REQUEST_TIMEOUT)
            if resp.is_success:
                return True
        except httpx.HTTPError:
            pass  # 연결 실패·timeout — 아래에서 재시도
        if i < CALLBACK_RETRIES - 1:
            await asyncio.sleep(CALLBACK_BACKOFF_BASE * (2 ** i))
    return False
