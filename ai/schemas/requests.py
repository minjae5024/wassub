from pydantic import BaseModel, ConfigDict, Field


class NoticeAnalysisRequest(BaseModel):
    """POST /api/v1/notices/analyze 요청 본문. backend가 camelCase JSON으로 보낸다."""

    model_config = ConfigDict(populate_by_name=True)

    notice_id: int = Field(alias="noticeId")
    raw_text: str = Field(alias="rawText")
    channel_name: str | None = Field(default=None, alias="channelName")
