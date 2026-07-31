import hmac

from fastapi import Header, HTTPException, status

from core.config import settings


def verify_internal_api_key(x_internal_api_key: str = Header(...)) -> None:
    """backend가 POST /api/v1/notices/analyze 호출 시 보내는 X-Internal-Api-Key 헤더를 검증한다."""
    if not hmac.compare_digest(x_internal_api_key, settings.internal_api_key):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED, detail="내부 API 키가 유효하지 않습니다."
        )
