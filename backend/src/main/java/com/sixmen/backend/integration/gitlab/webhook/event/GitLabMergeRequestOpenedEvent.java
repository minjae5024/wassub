package com.sixmen.backend.integration.gitlab.webhook.event;

import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookPayload;

/**
 * GitLab MR이 {@code open} 액션으로 수신됐을 때 발행된다. 리스너가 재파싱 없이
 * {@code GitLabMergeRequestMattermostMessageFormatter.format(payload)}를 그대로 호출할 수
 * 있도록 파싱된 payload를 그대로 싣는다(flows/gitlab-mr-mattermost-notification.md §4).
 *
 * <p>Why: 대시보드 SSE용 {@code GitLabMergeRequestEvent}와 분리한다. 그쪽은 식별자
 * (workspaceId/projectId/mrIid/action)만 싣는 "MR이 바뀌었다" 신호라 메시지를 만들 수 없고,
 * 모든 action을 흘려보내므로 여기에 얹으면 open이 아닌 이벤트까지 채널에 게시된다.
 */
public record GitLabMergeRequestOpenedEvent(Long workspaceId, GitLabWebhookPayload payload) {
}
