package com.sixmen.backend.integration.mattermost.webhook.outgoing.dto;

/**
 * Mattermost Outgoing Webhook이 트리거 시 전달하는 요청 페이로드.
 *
 * @see <a href="https://developers.mattermost.com/integrate/webhooks/outgoing/">Mattermost Outgoing Webhooks</a>
 */
public record MattermostOutgoingWebhookRequest(
        String token,
        String teamId,
        String teamDomain,
        String channelId,
        String channelName,
        String timestamp,
        String postId,
        String userId,
        String userName,
        String text,
        String triggerWord
) {
}
