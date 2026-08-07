package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.webhook.GitLabWebhookSetupService;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookSetupResponse;
import com.sixmen.backend.workspace.controller.api.GitLabWebhookSetupApi;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/gitlab/webhook-secret")
public class GitLabWebhookSetupController implements GitLabWebhookSetupApi {
    private final GitLabWebhookSetupService service;

    @Override
    @PostMapping
    public ApiResponse<GitLabWebhookSetupResponse> issue(@AuthenticationPrincipal Long userId,
                                                          @PathVariable @Min(1) Long workspaceId) {
        return ApiResponse.success(service.issue(userId, workspaceId));
    }
}
