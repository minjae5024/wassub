import logging
import re

import httpx

from core.config import settings

logger = logging.getLogger(__name__)

# GMS는 base-url 뒤에 업스트림 도메인을 경로 세그먼트로 요구하는 리버스 프록시다.
# OpenAI 호환 엔드포인트는 target domain이 api.openai.com이어야 한다.
CHAT_COMPLETIONS_PATH = "/api.openai.com/v1/chat/completions"

_CODE_FENCE_START = re.compile(r"^```(?:json)?\s*", re.IGNORECASE)
_CODE_FENCE_END = re.compile(r"```\s*$")


def sanitize(raw: str) -> str:
    """GMS 응답에 섞여 나오는 마크다운 코드펜스와 앞뒤 공백을 제거한다."""
    if not raw:
        return ""
    result = raw.strip()
    result = _CODE_FENCE_START.sub("", result)
    result = _CODE_FENCE_END.sub("", result)
    return result.strip()


class GmsApiError(Exception):
    """GMS 호출 실패(네트워크/타임아웃/빈 응답)."""


class GmsClient:
    """GMS 게이트웨이(gpt-4.1-nano) 호출. OpenAI Chat Completions 호환 REST 하나만 쓴다."""

    def __init__(self) -> None:
        self._client = httpx.Client(
            base_url=settings.gms_base_url,
            headers={"Authorization": f"Bearer {settings.gms_api_key}"},
            timeout=15.0,
        )

    def ask(self, system_prompt: str, user_message: str) -> str:
        """system/user 메시지 한 쌍으로 GMS에 응답을 요청하고 첫 번째 choice의 텍스트를 반환한다."""
        body = {
            "model": settings.gms_model,
            "messages": [
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": user_message},
            ],
            # 문법적으로 깨진 JSON이 나오지 않도록 강제한다(코드펜스도 붙지 않음).
            "response_format": {"type": "json_object"},
        }
        try:
            response = self._client.post(CHAT_COMPLETIONS_PATH, json=body)
            response.raise_for_status()
        except httpx.HTTPError as exc:
            logger.error("GMS 호출 실패", exc_info=exc)
            raise GmsApiError("GMS 호출 실패") from exc

        data = response.json()
        choices = data.get("choices") or []
        if not choices:
            raise GmsApiError("GMS 응답에 choices가 없음")

        return choices[0]["message"]["content"]

    def close(self) -> None:
        self._client.close()


gms_client = GmsClient()
