package com.sixmen.backend.integration.gitlab.webhook.mattermost;

import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookPayload;
import java.util.List;
import java.util.stream.Collectors;

/**
 * MR open 웹훅 payload를 Mattermost 메시지 본문으로 만든다.
 *
 * <p>마크다운 특수문자를 이스케이프하지 않는다 — 본문(description)은 아예 읽지 않고
 * 한 줄짜리 {@code title}과 실명만 쓰므로 복잡한 마크다운이 섞일 위험이 작다고 보고
 * 원문을 그대로 게시한다(flows/gitlab-mr-mattermost-notification.md §2).
 */
public final class GitLabMergeRequestMattermostMessageFormatter {

    private GitLabMergeRequestMattermostMessageFormatter() {
    }

    public static String format(GitLabWebhookPayload payload) {
        GitLabWebhookPayload.ObjectAttributes attrs = payload.objectAttributes();
        StringBuilder message = new StringBuilder();
        // draft MR이면 GitLab이 title에 "Draft: "를 붙여서 보낸다. 벗기지 않고 그대로 쓴다 —
        // GitLab UI 표시 관례와 같고, 벗기는 파싱은 원래 "Draft:"로 시작하는 제목을 오탐한다.
        message.append("📣 새 MR: ").append(attrs.title()).append('\n');
        message.append("게시자: ").append(payload.user().name()).append('\n');
        String assignees = formatAssignees(payload.assignees());
        if (assignees != null) {
            message.append("담당자: ").append(assignees).append('\n');
        }
        message.append(attrs.url());
        return message.toString();
    }

    // Why: "@실명"은 일반 텍스트다. Mattermost 실제 멘션(핑)이 되려면 MM username이 필요한데
    // 이 메시지는 MM 계정 매핑을 쓰지 않는다 — 눈으로 담당자를 식별하는 용도다.
    private static String formatAssignees(List<GitLabWebhookPayload.Assignee> assignees) {
        if (assignees == null || assignees.isEmpty()) {
            return null;
        }
        return assignees.stream()
                .map(assignee -> "@" + assignee.name())
                .collect(Collectors.joining(", "));
    }
}
