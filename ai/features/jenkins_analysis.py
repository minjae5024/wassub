import asyncio
import json
import logging
from typing import Optional

from pydantic import BaseModel, Field

from pr_agent.algo.ai_handlers.base_ai_handler import get_ai_handler
from pr_agent.algo.ai_handlers.openai_ai_handler import OpenAIHandler

logger = logging.getLogger(__name__)


class JenkinsAnalysisResult(BaseModel):
    summary: str = Field(description="에러 요약")
    failing_file: Optional[str] = Field(default=None, description="실패 원인 발생 파일 및 라인")
    root_cause: str = Field(description="근본 원인 분석")
    suggested_fix: str = Field(description="수정 조치 제안 코드/설명")


JENKINS_ANALYSIS_SYSTEM_PROMPT = """너는 CI/CD 빌드 로그 및 예외 스택트레이스를 분석하는 수석 DevOps & 백엔드 엔지니어다.
전달받은 젠킨스 콘솔 에러 로그(logSnippet)를 분석하여 다음 항목을 한국어로 명확히 요약하라:
1. summary: 에러 요약 (한 줄)
2. failing_file: 실패 원인이 발생한 파일명 및 라인 번호 (예: UserService.java:L42, 없으면 null)
3. root_cause: 에러의 근본 원인 상세 설명
4. suggested_fix: 문제를 해결하기 위한 코드 수정안 또는 조치 방법

응답은 반드시 요청된 JSON 구조를 준수해야 한다."""


def analyze_jenkins_log_sync(target: dict) -> dict:
    """JENKINS_FAILURE_ANALYSIS executor 동기 함수 (runner 스레드 안에서 호출됨)."""
    return asyncio.run(_analyze_jenkins_log_async(target))


async def _analyze_jenkins_log_async(target: dict) -> dict:
    log_snippet = target.get("logSnippet", "")
    job_name = target.get("jobName", "")
    build_number = target.get("buildNumber", "")

    user_prompt = f"Job Name: {job_name}\nBuild Number: {build_number}\n\nConsole Log Snippet:\n```\n{log_snippet}\n```"

    handler: OpenAIHandler = get_ai_handler()
    raw_response, _ = await handler.chat(
        system_prompt=JENKINS_ANALYSIS_SYSTEM_PROMPT,
        user_prompt=user_prompt,
    )

    try:
        cleaned = raw_response.strip()
        if cleaned.startswith("```json"):
            cleaned = cleaned[7:]
        if cleaned.startswith("```"):
            cleaned = cleaned[3:]
        if cleaned.endswith("```"):
            cleaned = cleaned[:-3]

        parsed = json.loads(cleaned.strip())
        validated = JenkinsAnalysisResult(**parsed)
        data_dict = validated.model_dump()
    except Exception as exc:
        logger.warning(f"Failed to parse LLM response as JSON: {exc}. Returning raw response.")
        data_dict = {
            "summary": f"Build failure in {job_name} #{build_number}",
            "failing_file": None,
            "root_cause": raw_response,
            "suggested_fix": "로그 및 스택트레이스를 직접 확인해주세요.",
        }

    markdown_report = (
        f"## 🚨 Jenkins 빌드 실패 원인 분석\n\n"
        f"**요약**: {data_dict['summary']}\n\n"
        f"**발생 위치**: `{data_dict.get('failing_file') or 'N/A'}`\n\n"
        f"### 🔍 근본 원인\n{data_dict['root_cause']}\n\n"
        f"### 💡 해결 제안\n{data_dict['suggested_fix']}"
    )

    return {
        "status": "reviewed",
        "markdown": markdown_report,
        "data": data_dict,
    }
