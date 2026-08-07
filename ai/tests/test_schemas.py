from datetime import date

from schemas.requests import NoticeAnalysisRequest
from schemas.responses import GmsNoticeAnalysis, NoticeAnalysisResultRequest


def test_notice_analysis_request_parses_camel_case_from_backend():
    request = NoticeAnalysisRequest.model_validate(
        {"noticeId": 1, "rawText": "공지 원문", "channelName": "town-square"}
    )

    assert request.notice_id == 1
    assert request.raw_text == "공지 원문"
    assert request.channel_name == "town-square"


def test_notice_analysis_request_channel_name_is_optional():
    request = NoticeAnalysisRequest.model_validate({"noticeId": 1, "rawText": "공지 원문"})

    assert request.channel_name is None


def test_success_result_maps_is_important_to_action_required():
    gms_result = GmsNoticeAnalysis(
        is_important=True, deadline=date(2026, 8, 1), summary="요약", keywords=["a", "b"]
    )

    request = NoticeAnalysisResultRequest.success(gms_result)
    dumped = request.model_dump(by_alias=True, mode="json")

    assert dumped == {
        "status": "SUCCESS",
        "summary": "요약",
        "keywords": ["a", "b"],
        "actionRequired": True,
        "deadline": "2026-08-01",
    }


def test_failed_result_has_status_only_and_rest_none():
    request = NoticeAnalysisResultRequest.failed()
    dumped = request.model_dump(by_alias=True)

    assert dumped == {
        "status": "FAILED",
        "summary": None,
        "keywords": None,
        "actionRequired": None,
        "deadline": None,
    }
