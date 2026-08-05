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
