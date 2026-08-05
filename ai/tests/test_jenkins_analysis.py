from unittest.mock import AsyncMock, patch
import pytest
from features.jenkins_analysis import JenkinsAnalysisResult, analyze_jenkins_log_sync


def test_jenkins_analysis_result_schema():
    data = {
        "summary": "UserServiceTest failed",
        "failing_file": "UserService.java:42",
        "root_cause": "NullPointer Exception",
        "suggested_fix": "userRepository.findById(id).orElseThrow()",
    }
    result = JenkinsAnalysisResult(**data)
    assert result.summary == "UserServiceTest failed"
    assert result.failing_file == "UserService.java:42"
    assert result.root_cause == "NullPointer Exception"
    assert result.suggested_fix == "userRepository.findById(id).orElseThrow()"


def test_jenkins_analysis_result_schema_optional_failing_file():
    data = {
        "summary": "Build failed due to timeout",
        "failing_file": None,
        "root_cause": "Network connection timeout",
        "suggested_fix": "Check network connectivity",
    }
    result = JenkinsAnalysisResult(**data)
    assert result.summary == "Build failed due to timeout"
    assert result.failing_file is None


def test_analyze_jenkins_log_sync_success():
    target = {
        "jobName": "be-ci",
        "buildNumber": 123,
        "logSnippet": "NullPointerException at UserService.java:42",
    }

    mock_llm_response = '{"summary": "NPE", "failing_file": "UserService.java:42", "root_cause": "null ref", "suggested_fix": "fix null"}'

    with patch("features.jenkins_analysis.get_ai_handler") as mock_get_handler:
        handler = AsyncMock()
        handler.chat.return_value = (mock_llm_response, 100)
        mock_get_handler.return_value = handler

        result = analyze_jenkins_log_sync(target)
        assert result["status"] == "reviewed"
        assert result["data"]["summary"] == "NPE"
        assert result["data"]["failing_file"] == "UserService.java:42"
        assert result["data"]["root_cause"] == "null ref"
        assert result["data"]["suggested_fix"] == "fix null"
        assert "🚨 Jenkins 빌드 실패 원인 분석" in result["markdown"]


def test_analyze_jenkins_log_sync_markdown_codeblock():
    target = {
        "jobName": "fe-ci",
        "buildNumber": 456,
        "logSnippet": "Syntax error in App.tsx",
    }

    mock_llm_response = """```json
{
  "summary": "Syntax Error",
  "failing_file": "App.tsx:10",
  "root_cause": "Missing semicolon",
  "suggested_fix": "Add semicolon"
}
```"""

    with patch("features.jenkins_analysis.get_ai_handler") as mock_get_handler:
        handler = AsyncMock()
        handler.chat.return_value = (mock_llm_response, 100)
        mock_get_handler.return_value = handler

        result = analyze_jenkins_log_sync(target)
        assert result["status"] == "reviewed"
        assert result["data"]["summary"] == "Syntax Error"
        assert result["data"]["failing_file"] == "App.tsx:10"


def test_analyze_jenkins_log_sync_fallback_on_invalid_json():
    target = {
        "jobName": "be-ci",
        "buildNumber": 789,
        "logSnippet": "Unknown error occurred",
    }

    mock_llm_response = "This is raw unformatted text analysis."

    with patch("features.jenkins_analysis.get_ai_handler") as mock_get_handler:
        handler = AsyncMock()
        handler.chat.return_value = (mock_llm_response, 100)
        mock_get_handler.return_value = handler

        result = analyze_jenkins_log_sync(target)
        assert result["status"] == "reviewed"
        assert result["data"]["summary"] == "Build failure in be-ci #789"
        assert result["data"]["failing_file"] is None
        assert result["data"]["root_cause"] == "This is raw unformatted text analysis."
