"""전역 예외 처리.

notice와 review 양쪽에 공통으로 적용되는 exception_handler를 등록한다.
현재는 뼈대만 둔다 — 기능별 커스텀 예외(예: NoticeAnalysisFailedError)가
전역 응답 포맷을 가져야 하면 여기에 핸들러를 추가한다.

등록 방식: main.py가 app 객체를 넘겨 register_exception_handlers(app)를 호출.
core/security.py가 Depends 함수를 제공하듯, 이 모듈은 핸들러 등록 함수를 제공한다.
"""
import logging

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

logger = logging.getLogger(__name__)


def register_exception_handlers(app: FastAPI) -> None:
    """앱에 전역 예외 핸들러를 등록한다.

    main.py에서 app 생성 직후 호출한다:
        register_exception_handlers(app)
    """

    @app.exception_handler(Exception)
    async def unhandled_exception_handler(request: Request, exc: Exception) -> JSONResponse:
        """잡히지 않은 예외의 마지막 안전망.

        비즈니스 로직에서 try/except로 처리하지 못한 예외가 500과 함께 스택 트레이스
        본문으로 새어나가지 않도록 정규화한다. 상세는 로그로만 남긴다.
        """
        logger.error("처리되지 않은 예외: %s %s", request.method, request.url.path, exc_info=exc)
        return JSONResponse(
            status_code=500,
            content={"detail": "내부 서버 오류"},
        )
