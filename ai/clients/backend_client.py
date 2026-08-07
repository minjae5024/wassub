import logging

import httpx

from core.config import settings
from schemas.responses import NoticeAnalysisResultRequest

logger = logging.getLogger(__name__)

INTERNAL_API_KEY_HEADER = "X-Internal-Api-Key"


class BackendClient:
    """backend(Java) 호출. 실패 시 재시도 큐 없이 로그만 남기고 넘어간다(스펙 §backend 호출 실패 처리)."""

    def __init__(self) -> None:
        self._client = httpx.Client(
            base_url=settings.backend_base_url,
            headers={INTERNAL_API_KEY_HEADER: settings.internal_ai_api_key},
            timeout=5.0,
            transport=httpx.HTTPTransport(retries=1),
        )

    def patch_result(self, notice_id: int, result: NoticeAnalysisResultRequest) -> None:
        """분석 완료(성공/실패) 결과를 backend에 반영한다. 실패해도 예외를 올리지 않는다."""
        try:
            response = self._client.patch(
                f"/api/ai/notices/{notice_id}",
                json=result.model_dump(by_alias=True, mode="json"),
            )
            response.raise_for_status()
        except httpx.HTTPError as exc:
            logger.error("backend 공지 분석 결과 반영 실패: noticeId=%s", notice_id, exc_info=exc)

    def close(self) -> None:
        self._client.close()


backend_client = BackendClient()
