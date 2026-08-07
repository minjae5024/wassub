import asyncio
import logging
import sys

# Windows 환경에서 psycopg3 async pool이 ProactorEventLoop와 호환되지 않는 문제 해결
if sys.platform == "win32":
    asyncio.set_event_loop_policy(asyncio.WindowsSelectorEventLoopPolicy())

from fastapi import BackgroundTasks, Depends, FastAPI

from clients.backend_client import backend_client
from core.exceptions import register_exception_handlers
from core.lifespan import lifespan
from core.security import verify_internal_api_key
from features.notice_analysis import NoticeAnalysisFailedError, analyze
from jobs.router import router as jobs_router
from schemas.requests import NoticeAnalysisRequest
from schemas.responses import NoticeAnalysisResultRequest

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

app = FastAPI(title="ssafyhub AI 어시스트", lifespan=lifespan)

# RawContextMiddleware / starlette_context는 제거했다 — PAT가 이제 함수 인자로
# 도구에 직접 전달되므로(worker → runner → AiAgent → PRReviewer → GitLabProvider),
# HTTP 요청 컨텍스트 기반 설정 주입이 더 이상 필요 없다.
register_exception_handlers(app)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok"}


@app.post("/api/v1/notices/analyze", dependencies=[Depends(verify_internal_api_key)])
def receive_notice(request: NoticeAnalysisRequest, background_tasks: BackgroundTasks) -> dict:
    background_tasks.add_task(_analyze_and_report, request.notice_id, request.raw_text)
    return {}


app.include_router(jobs_router)


def _analyze_and_report(notice_id: int, raw_text: str) -> None:
    try:
        result = analyze(raw_text)
    except NoticeAnalysisFailedError:
        backend_client.patch_result(notice_id, NoticeAnalysisResultRequest.failed())
        return

    backend_client.patch_result(notice_id, NoticeAnalysisResultRequest.success(result))
