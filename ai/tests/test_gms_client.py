from core.gms_client import sanitize


def test_sanitize_strips_json_code_fence():
    raw = '```json\n{"summary": "ok"}\n```'
    assert sanitize(raw) == '{"summary": "ok"}'


def test_sanitize_strips_bare_code_fence():
    raw = '```\n{"summary": "ok"}\n```'
    assert sanitize(raw) == '{"summary": "ok"}'


def test_sanitize_returns_input_unchanged_when_no_fence():
    raw = '{"summary": "ok"}'
    assert sanitize(raw) == '{"summary": "ok"}'


def test_sanitize_returns_empty_string_for_none_or_empty():
    assert sanitize("") == ""
