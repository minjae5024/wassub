package com.sixmen.backend.integration.gitlab.webhook.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "GitLab webhook 수동 설정 정보")
public record GitLabWebhookSetupResponse(
        @Schema(description = "GitLab webhook callback URL") String callbackUrl,
        @Schema(description = "한 번만 표시되는 webhook secret") String secret
) {}
