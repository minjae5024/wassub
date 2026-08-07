"""classify_review_exception — 예외 → (error_code, retryable) 분류 테스트 (README §6).

retry_with_fallback_models와 get_git_provider_with_context가 원인을
`raise ... from e`로 뭉개므로 __cause__ 체인 추적이 핵심이다.
"""
import gitlab
import httpx
import openai

from pr_agent.tools.pr_reviewer import classify_review_exception


def _openai_error(cls, status: int, message: str = "err"):
    resp = httpx.Response(status, request=httpx.Request("POST", "http://gms.test"))
    return cls(message, response=resp, body=None)


def test_rate_limit():
    e = _openai_error(openai.RateLimitError, 429)
    assert classify_review_exception(e) == ("RATE_LIMITED", False)


def test_context_too_long():
    e = _openai_error(openai.BadRequestError, 400,
                      "This model's maximum context length is 128000 tokens")
    assert classify_review_exception(e) == ("CONTEXT_TOO_LONG", False)


def test_gitlab_auth():
    e = gitlab.GitlabAuthenticationError(response_code=401)
    assert classify_review_exception(e) == ("GITLAB_AUTH", False)


def test_gitlab_not_found():
    e = gitlab.GitlabGetError(response_code=404)
    assert classify_review_exception(e) == ("GITLAB_NOT_FOUND", False)


def test_gitlab_5xx_is_retryable():
    e = gitlab.GitlabGetError(response_code=503)
    assert classify_review_exception(e) == ("GITLAB_UNAVAILABLE", True)


def test_cause_chain_is_followed():
    """retry_with_fallback_models의 뭉개진 예외에서 원인을 찾아낸다."""
    cause = _openai_error(openai.RateLimitError, 429)
    try:
        raise Exception("Failed to generate prediction with any model") from cause
    except Exception as wrapped:
        assert classify_review_exception(wrapped) == ("RATE_LIMITED", False)


def test_factory_valueerror_chain():
    """get_git_provider_with_context의 ValueError 래핑에서도 원인을 찾는다."""
    cause = gitlab.GitlabAuthenticationError(response_code=401)
    try:
        raise ValueError("Failed to get git provider for 17!42") from cause
    except ValueError as wrapped:
        assert classify_review_exception(wrapped) == ("GITLAB_AUTH", False)


def test_unknown():
    assert classify_review_exception(RuntimeError("?")) == ("UNKNOWN", False)
