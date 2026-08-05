package com.sixmen.backend.integration.gitlab.webhook.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "GitLab webhook 등록 결과")
public record GitLabWebhookSetupResponse(
        @Schema(description = "GitLab에 등록된 webhook callback URL") String callbackUrl,
        @Schema(description = "GitLab webhook ID") Long hookId
) {}
