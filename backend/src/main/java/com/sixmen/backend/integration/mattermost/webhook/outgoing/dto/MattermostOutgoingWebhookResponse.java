package com.sixmen.backend.integration.mattermost.webhook.outgoing.dto;

/**
 * Mattermost Outgoing Webhook 트리거에 대한 동기 응답.
 *
 * @see <a href="https://developers.mattermost.com/integrate/webhooks/outgoing/">Mattermost Outgoing Webhooks</a>
 */
public record MattermostOutgoingWebhookResponse(String text) {
}
