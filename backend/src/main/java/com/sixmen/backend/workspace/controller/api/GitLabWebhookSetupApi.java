package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookSetupResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "Workspace GitLab Webhook", description = "GitLab webhook secret 발급 API")
public interface GitLabWebhookSetupApi {
    @Operation(summary = "GitLab webhook secret 발급", description = "OWNER에게만 secret 원문을 한 번 반환합니다.")
    ApiResponse<GitLabWebhookSetupResponse> issue(@AuthenticationPrincipal Long userId,
                                                  @PathVariable @Min(1) Long workspaceId);
}
