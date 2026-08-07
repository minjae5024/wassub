from pr_agent.algo.utils import convert_to_markdown_v2


def test_convert_to_markdown_v2_closes_gfm_table():
    result = convert_to_markdown_v2(
        {
            "review": {
                "relevant_tests": "No",
                "key_issues_to_review": [],
                "security_concerns": "No",
            }
        },
        gfm_supported=True,
    )

    assert result.endswith("</table>\n")


def test_convert_to_markdown_v2_omits_no_finding_lines():
    """이상 없음"인 테스트·TODO 줄은 렌더링하지 않는다 (매 리뷰마다 쌓이는 잡음)."""
    result = convert_to_markdown_v2(
        {
            "review": {
                "relevant_tests": "yes",
                "todo_sections": "No",
            }
        },
        gfm_supported=True,
    )

    assert "테스트" not in result
    assert "TODO" not in result


def test_convert_to_markdown_v2_keeps_finding_lines():
    """반대로 경고(테스트 없음)는 남는다 — 억제 대상은 정상 상태뿐이다."""
    result = convert_to_markdown_v2(
        {"review": {"relevant_tests": "No"}},
        gfm_supported=True,
    )

    assert "관련 테스트 없음" in result


def test_convert_to_markdown_v2_renders_custom_fields_with_break():
    """SSAGY 커스텀 서술형 필드는 아이콘 + 한국어 라벨 + 본문 줄바꿈으로 렌더링한다.

    Spring이 "## 🤖 AI 코드 리뷰"를 앞에 붙이므로 여기서 제목을 또 쓰지 않는다.
    """
    result = convert_to_markdown_v2(
        {"review": {"change_summary": "요약 본문."}},
        gfm_supported=True,
    )

    assert "📋&nbsp;<strong>변경 요약</strong><br><br>" in result
    assert "PR Reviewer Guide" not in result
