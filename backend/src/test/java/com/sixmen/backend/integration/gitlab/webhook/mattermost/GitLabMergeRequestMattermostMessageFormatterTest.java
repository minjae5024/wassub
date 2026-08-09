package com.sixmen.backend.integration.gitlab.webhook.mattermost;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookPayload;
import java.util.List;
import org.junit.jupiter.api.Test;

class GitLabMergeRequestMattermostMessageFormatterTest {

    @Test
    void format_includesAssigneeLine_whenAssigneesPresent() {
        GitLabWebhookPayload payload = payload("로그인 기능 추가",
                List.of(new GitLabWebhookPayload.Assignee(1L, "김담당"),
                        new GitLabWebhookPayload.Assignee(2L, "이담당")));

        String message = GitLabMergeRequestMattermostMessageFormatter.format(payload);

        assertThat(message).isEqualTo(
                "📣 새 MR: 로그인 기능 추가\n게시자: 홍길동\n담당자: @김담당, @이담당\nhttps://lab.ssafy.com/mr/7");
    }

    @Test
    void format_omitsAssigneeLine_whenAssigneesEmpty() {
        String message = GitLabMergeRequestMattermostMessageFormatter.format(payload("로그인 기능 추가", List.of()));

        assertThat(message).isEqualTo("📣 새 MR: 로그인 기능 추가\n게시자: 홍길동\nhttps://lab.ssafy.com/mr/7");
    }

    @Test
    void format_omitsAssigneeLine_whenAssigneesNull() {
        String message = GitLabMergeRequestMattermostMessageFormatter.format(payload("로그인 기능 추가", null));

        assertThat(message).isEqualTo("📣 새 MR: 로그인 기능 추가\n게시자: 홍길동\nhttps://lab.ssafy.com/mr/7");
    }

    // GitLab이 draft MR의 title에 붙여 보내는 "Draft: " 접두어를 벗기지 않고 그대로 게시한다.
    @Test
    void format_keepsDraftPrefix_asGitLabSendsIt() {
        String message = GitLabMergeRequestMattermostMessageFormatter.format(
                payload("Draft: 로그인 기능 추가", List.of()));

        assertThat(message).startsWith("📣 새 MR: Draft: 로그인 기능 추가\n");
    }

    private GitLabWebhookPayload payload(String title, List<GitLabWebhookPayload.Assignee> assignees) {
        GitLabWebhookPayload.ObjectAttributes attrs = new GitLabWebhookPayload.ObjectAttributes(
                7L, title, "open", "https://lab.ssafy.com/mr/7",
                null, null, null, null, null, null, null, null);
        return new GitLabWebhookPayload(
                null, new GitLabWebhookPayload.Project(502L), null, null, null, null,
                new GitLabWebhookPayload.User(1L, "홍길동"), attrs, assignees, null);
    }
}
