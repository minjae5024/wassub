from datetime import date
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field


class GmsNoticeAnalysis(BaseModel):
    """GMS 응답 JSON 파싱 전용 스키마. GMS가 내려주는 원본 키(snake_case, is_important)를 그대로 받는다."""

    is_important: bool
    deadline: date | None = None
    summary: str
    keywords: list[str]


class NoticeAnalysisResultRequest(BaseModel):
    """backend PATCH /api/ai/notices/{id} 요청 본문. status가 FAILED면 나머지는 전부 None이다."""

    model_config = ConfigDict(populate_by_name=True)

    status: Literal["SUCCESS", "FAILED"]
    summary: str | None = None
    keywords: list[str] | None = None
    action_required: bool | None = Field(default=None, alias="actionRequired")
    deadline: date | None = None

    @classmethod
    def success(cls, result: GmsNoticeAnalysis) -> "NoticeAnalysisResultRequest":
        return cls(
            status="SUCCESS",
            summary=result.summary,
            keywords=result.keywords,
            action_required=result.is_important,
            deadline=result.deadline,
        )

    @classmethod
    def failed(cls) -> "NoticeAnalysisResultRequest":
        return cls(status="FAILED")
