"""YAML 파싱 실패가 PARSE_FAILED로 정규화되는지 검증 (README §6).

회귀 방지 대상 두 갈래:
  A) load_yaml이 {}를 반환 → 예전엔 status=reviewed + markdown=""로 나가서
     Spring이 "성공"으로 받고 사용자는 빈 코멘트를 겪었다.
  B) load_yaml이 None을 반환 → `'review' not in None`이 TypeError를 던져
     error_code가 UNKNOWN으로 뭉개졌다 (원인 정보 손실).
"""
import asyncio
from unittest.mock import MagicMock, patch

import pytest

from pr_agent.tools.pr_reviewer import PRReviewer


def _reviewer_stub(prepare_result: str):
    """run()만 격리 실행하기 위한 최소 스텁."""
    r = MagicMock(spec=PRReviewer)
    r.pr_url = "https://lab.ssafy.com/g/p/-/merge_requests/1"
    r.git_provider = MagicMock()
    r.git_provider.get_files.return_value = [{"new_path": "a.py"}]
    r.incremental = type("I", (), {"is_incremental": False})()
    r.prediction = "garbage that is not yaml"
    r.review_data = {}
    r._prepare_pr_review = lambda: prepare_result
    return r


def _prepare_stub():
    s = MagicMock(spec=PRReviewer)
    s.incremental = type("I", (), {"is_incremental": False})()
    s.prediction = "not: valid: yaml: at: all"
    s.review_data = {}
    s.pr_url = "https://lab.ssafy.com/g/p/-/merge_requests/1"
    return s


@pytest.mark.parametrize("bad_yaml", [None, {}, {"nothing": 1}])
def test_prepare_review_returns_empty_without_crashing(bad_yaml):
    """None이어도 TypeError 없이 ""를 반환해야 한다 (갈래 B 회귀 방지)."""
    with patch("pr_agent.tools.pr_reviewer.load_yaml", return_value=bad_yaml):
        assert PRReviewer._prepare_pr_review(_prepare_stub()) == ""


def test_empty_review_reports_parse_failed():
    """빈 마크다운은 reviewed가 아니라 failed/PARSE_FAILED여야 한다 (갈래 A)."""
    async def _noop(*a, **k):
        return None

    with patch("pr_agent.tools.pr_reviewer.retry_with_fallback_models", _noop):
        out = asyncio.run(PRReviewer.run(_reviewer_stub("")))

    assert out["status"] == "failed"
    assert out["error_code"] == "PARSE_FAILED"
    assert out["retryable"] is True
    assert out["markdown"] == ""


def test_successful_review_still_reported_as_reviewed():
    """정상 경로가 위 게이트에 걸려 실패로 바뀌지 않는지 확인."""
    async def _noop(*a, **k):
        return None

    with patch("pr_agent.tools.pr_reviewer.retry_with_fallback_models", _noop):
        out = asyncio.run(PRReviewer.run(_reviewer_stub("## PR Reviewer Guide 🔍")))

    assert out["status"] == "reviewed"
    assert out["markdown"] == "## PR Reviewer Guide 🔍"
