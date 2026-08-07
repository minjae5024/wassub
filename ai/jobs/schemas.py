"""job 접수·조회 계약 (docs/review/README.md §7). Spring이 camelCase JSON으로 보낸다."""
from datetime import datetime
from typing import Optional

from pydantic import BaseModel, ConfigDict, Field


class JobRequest(BaseModel):
    """POST /internal/ai/jobs 요청 본문 (①). PAT는 싣지 않는다 — 메타데이터만."""

    model_config = ConfigDict(populate_by_name=True)

    job_id: str = Field(alias="jobId", min_length=1)
    job_type: str = Field(alias="jobType", min_length=1)
    workspace_id: int = Field(alias="workspaceId")
    # 작업별 식별자. job_type에 따라 키가 다르다:
    #   MR_REVIEW: {"projectId": 17, "mrIid": 42, "headSha": "abc123"}
    #   JENKINS_FAILURE_ANALYSIS (미래): {"jobName": "build", "buildNumber": 123}
    target: dict = Field(alias="target")


class JobStatusResponse(BaseModel):
    """GET /internal/ai/jobs/{jobId} 응답 (④, 디버깅·테스트 전용).

    result 본문은 반환하지 않는다 — 상태 추적이 목적이고 리뷰 본문은
    callback으로 이미 Spring에 전달된다.
    """

    model_config = ConfigDict(populate_by_name=True)

    job_id: str = Field(alias="jobId")
    status: str
    attempt: int
    skip_reason: Optional[str] = Field(default=None, alias="skipReason")
    error_code: Optional[str] = Field(default=None, alias="errorCode")
    created_at: datetime = Field(alias="createdAt")
    updated_at: datetime = Field(alias="updatedAt")
