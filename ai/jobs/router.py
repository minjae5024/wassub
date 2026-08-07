"""AI job 라우터 (docs/review/README.md §7).

  ① POST /internal/ai/jobs        — Spring의 작업 접수. INSERT 후 즉시 202.
  ④ GET  /internal/ai/jobs/{id}   — 디버깅·테스트 전용 상태 조회.

수신부는 리뷰를 하지 않는다 — DB에 넣고 바로 반환하며, 처리는 lifespan에서
뜬 worker가 한다 (§4.0). 결과는 HTTP 응답이 아니라 worker의 callback(③)으로
Spring에 전달된다.

인증은 core/security.py의 X-Internal-Api-Key + hmac.compare_digest를 재사용한다.
"""
from fastapi import APIRouter, Depends, HTTPException, status

from core.security import verify_internal_api_key
from jobs import db, store
from jobs.schemas import JobRequest, JobStatusResponse

router = APIRouter(dependencies=[Depends(verify_internal_api_key)])


@router.post("/internal/ai/jobs", status_code=status.HTTP_202_ACCEPTED)
async def accept_job(payload: JobRequest) -> dict:
    """작업 접수 (①). 같은 jobId 재전송은 ON CONFLICT로 무시하고 202 (멱등).

    저장(commit)에 실패하면 예외가 그대로 올라가 500 — 202를 돌려주지 않는다.
    """
    await store.insert_job(
        db.pool,
        job_id=payload.job_id,
        job_type=payload.job_type,
        workspace_id=payload.workspace_id,
        target=payload.target,
    )
    return {"jobId": payload.job_id}


@router.get("/internal/ai/jobs/{job_id}", response_model=JobStatusResponse,
            response_model_by_alias=True)
async def get_job_status(job_id: str) -> JobStatusResponse:
    """상태 조회 (④). Spring용이 아니라 개발 중 디버깅용이다 (§7.4)."""
    row = await store.get_job(db.pool, job_id)
    if row is None:
        raise HTTPException(status_code=404, detail="job not found")
    return JobStatusResponse(
        job_id=row["job_id"],
        status=row["status"],
        attempt=row["attempt"],
        skip_reason=row["skip_reason"],
        error_code=row["error_code"],
        created_at=row["created_at"],
        updated_at=row["updated_at"],
    )
