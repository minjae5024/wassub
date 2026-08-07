import logging
from datetime import datetime

from pydantic import ValidationError

from core.gms_client import gms_client, sanitize
from schemas.responses import GmsNoticeAnalysis

logger = logging.getLogger(__name__)

SYSTEM_PROMPT = """
너는 조직의 대시보드 시스템을 위해 공지사항 데이터를 전문적으로 분석하는 AI야.
공지글의 내용을 분석해서 중요도 판단, 기한 추출, 핵심 요약, 정밀 키워드 3~4개를 추출하는 역할을 맡아.

[엄격한 출력 규칙]
1. 반드시 제시된 JSON 스키마 형식으로만 응답해.
2. 마크다운 코드 블록(예: ```json ... ```)을 절대로 사용하지 마.
3. 인사말, 부연 설명, 설명글은 완전히 제외하고 순수 JSON 텍스트만 출력해.
"""

USER_PROMPT_TEMPLATE = """
[현재 기준 시각]
오늘 날짜 및 시간: {now} (형식: YYYY-MM-DDTHH:mm:ss)

[분석할 공지사항 본문]
"{raw_text}"

[상세 분석 가이드라인]
1. "is_important" (중요도 - boolean):
    - 기한 내에 제출, 제출물 작성, 설문 응답 등 필수적으로 수행해야 하는 행동이 있다면 true.
    - 단순 전달, 뉴스, 자율 참여형 단순 안내글이라면 false.

2. "deadline" (마감 기한 - string 또는 null):
    - 공지 본문에 언급된 제출/마감 기한을 추출해.
    - "내일까지", "이번주 금요일까지" 같은 상대적인 표현은 [현재 기준 시각]을 기준으로 절대적인 날짜로 계산해.
    - 포맷: "YYYY-MM-DD" (날짜만, 시각 제외).
    - 명확한 기한이 언급되지 않았다면 null 반환.

3. "summary" (요약 - string):
    - 공지 핵심 내용을 1~2문장의 정중한 한국어(~해요체 또는 ~습니다체)로 요약해.

4. "keywords" (핵심 키워드 - string 배열):
    - 공지를 가장 잘 대표하는 핵심 명사 키워드를 정확히 3~4개 추출해.

[응답 JSON 스키마]
{{
"is_important": boolean,
"deadline": "string or null",
"summary": "string",
"keywords": ["string"]
}}
"""


class NoticeAnalysisFailedError(Exception):
    """GMS 호출 또는 응답 파싱 실패."""


def analyze(raw_text: str) -> GmsNoticeAnalysis:
    user_prompt = USER_PROMPT_TEMPLATE.format(
        now=datetime.now().strftime("%Y-%m-%dT%H:%M:%S"),
        raw_text=raw_text,
    )

    try:
        raw_response = gms_client.ask(SYSTEM_PROMPT, user_prompt)
    except Exception as exc:
        raise NoticeAnalysisFailedError("GMS 호출 실패") from exc

    sanitized = sanitize(raw_response)

    try:
        return GmsNoticeAnalysis.model_validate_json(sanitized)
    except ValidationError as exc:
        logger.error("GMS 공지 분석 응답 파싱 실패: %s", sanitized, exc_info=exc)
        raise NoticeAnalysisFailedError("GMS 응답 파싱 실패") from exc
