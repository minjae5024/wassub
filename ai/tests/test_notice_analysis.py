import pytest

from features import notice_analysis
from features.notice_analysis import NoticeAnalysisFailedError, analyze


def test_analyze_parses_sanitized_gms_json(monkeypatch):
    canned = """```json
{"is_important": true, "deadline": "2026-08-01", "summary": "요약입니다.", "keywords": ["a", "b", "c"]}
```"""
    monkeypatch.setattr(notice_analysis.gms_client, "ask", lambda system, user: canned)

    result = analyze("이번주 금요일까지 제출해주세요.")

    assert result.is_important is True
    assert str(result.deadline) == "2026-08-01"
    assert result.summary == "요약입니다."
    assert result.keywords == ["a", "b", "c"]


def test_analyze_raises_when_gms_call_fails(monkeypatch):
    def _raise(system, user):
        raise RuntimeError("boom")

    monkeypatch.setattr(notice_analysis.gms_client, "ask", _raise)

    with pytest.raises(NoticeAnalysisFailedError):
        analyze("아무 공지")


def test_analyze_raises_when_response_is_not_valid_json(monkeypatch):
    monkeypatch.setattr(notice_analysis.gms_client, "ask", lambda system, user: "이건 JSON이 아님")

    with pytest.raises(NoticeAnalysisFailedError):
        analyze("아무 공지")
