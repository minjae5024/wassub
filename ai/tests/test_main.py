from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

import core.security as security
import main


@pytest.fixture(autouse=True)
def fake_settings(monkeypatch):
    fake = SimpleNamespace(internal_api_key="real-internal-key")
    monkeypatch.setattr(security, "settings", fake)
    return fake


@pytest.fixture
def client():
    return TestClient(main.app)


def _body(**overrides):
    base = {"noticeId": 1, "rawText": "공지 원문"}
    base.update(overrides)
    return base


def test_receive_notice_valid_request_returns_200_and_schedules_analysis(client, monkeypatch):
    scheduled = []
    monkeypatch.setattr(
        main, "_analyze_and_report", lambda notice_id, raw_text: scheduled.append((notice_id, raw_text))
    )

    response = client.post(
        "/api/v1/notices/analyze",
        json=_body(),
        headers={"X-Internal-Api-Key": "real-internal-key"},
    )

    assert response.status_code == 200
    assert response.json() == {}
    assert scheduled == [(1, "공지 원문")]


def test_receive_notice_wrong_internal_api_key_returns_401(client):
    response = client.post(
        "/api/v1/notices/analyze",
        json=_body(),
        headers={"X-Internal-Api-Key": "wrong-key"},
    )

    assert response.status_code == 401


def test_receive_notice_missing_required_field_returns_422(client):
    response = client.post(
        "/api/v1/notices/analyze",
        json={"rawText": "공지 원문"},
        headers={"X-Internal-Api-Key": "real-internal-key"},
    )

    assert response.status_code == 422


def test_analyze_and_report_gms_failure_patches_backend_with_failed(monkeypatch):
    def _raise(raw_text):
        raise main.NoticeAnalysisFailedError()

    monkeypatch.setattr(main, "analyze", _raise)
    patched = []
    monkeypatch.setattr(
        main.backend_client, "patch_result", lambda notice_id, result: patched.append((notice_id, result))
    )

    main._analyze_and_report(1, "공지 원문")

    assert len(patched) == 1
    notice_id, result = patched[0]
    assert notice_id == 1
    assert result.status == "FAILED"
