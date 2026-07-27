package com.sixmen.backend.mattermost.webhook.incoming.dto;

import jakarta.validation.constraints.NotBlank;

public record MattermostIncomingWebhookRequest(
        @NotBlank String text
) {
}
