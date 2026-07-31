import logging

from fastapi import BackgroundTasks, Depends, FastAPI

from clients.backend_client import backend_client
from core.security import verify_internal_api_key
from features.notice_analysis import NoticeAnalysisFailedError, analyze
from schemas.requests import NoticeAnalysisRequest
from schemas.responses import NoticeAnalysisResultRequest

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

app = FastAPI(title="ssafyhub AI 어시스트")


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok"}


@app.post("/api/v1/notices/analyze", dependencies=[Depends(verify_internal_api_key)])
def receive_notice(request: NoticeAnalysisRequest, background_tasks: BackgroundTasks) -> dict:
    background_tasks.add_task(_analyze_and_report, request.notice_id, request.raw_text)
    return {}


def _analyze_and_report(notice_id: int, raw_text: str) -> None:
    try:
        result = analyze(raw_text)
    except NoticeAnalysisFailedError:
        backend_client.patch_result(notice_id, NoticeAnalysisResultRequest.failed())
        return

    backend_client.patch_result(notice_id, NoticeAnalysisResultRequest.success(result))
