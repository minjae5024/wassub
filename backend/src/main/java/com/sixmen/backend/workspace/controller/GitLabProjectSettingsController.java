package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.GitLabProjectSettingsService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectSettingsResponse;
import com.sixmen.backend.workspace.controller.api.GitLabProjectSettingsApi;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/gitlab/settings")
public class GitLabProjectSettingsController implements GitLabProjectSettingsApi {

    private final GitLabProjectSettingsService service;

    /**
     * Returns the merge request related settings of the connected GitLab project.
     */
    @Override
    @GetMapping
    public ApiResponse<GitLabProjectSettingsResponse> settings(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        return ApiResponse.success(service.settings(userId, workspaceId));
    }
}
