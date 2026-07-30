package com.sixmen.backend.integration.gitlab.webhook.dto;

public record GitLabWebhookReceipt(
        Outcome outcome, String event, String webhookId, Long projectId, Long workspaceId,
        String ref, Long mrIid, String action
) {
    public enum Outcome { ACCEPTED, DUPLICATE, IGNORED_EVENT, INVALID_PAYLOAD, UNKNOWN_PROJECT, INVALID_SECRET }
}
