package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.controller.api.GitLabProjectDashboardApi;
import com.sixmen.backend.workspace.controller.dto.GitLabEventQuery;
import com.sixmen.backend.integration.gitlab.service.GitLabProjectDashboardService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabLanguageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabMemberResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectEventResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/gitlab")
public class GitLabProjectDashboardController implements GitLabProjectDashboardApi {

    private final GitLabProjectDashboardService service;

    /**
     * Returns the connected GitLab project summary for the workspace dashboard.
     */
    @Override
    @GetMapping("/project")
    public ApiResponse<GitLabProjectResponse> project(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        return ApiResponse.success(service.project(userId, workspaceId));
    }

    /**
     * Returns the language breakdown for the connected GitLab project.
     */
    @Override
    @GetMapping("/languages")
    public ApiResponse<List<GitLabLanguageResponse>> languages(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        return ApiResponse.success(service.languages(userId, workspaceId));
    }

    /**
     * Returns project members for the connected GitLab project.
     */
    @Override
    @GetMapping("/members")
    public ApiResponse<GitLabPageResponse<GitLabMemberResponse>> members(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        return ApiResponse.success(service.members(userId, workspaceId));
    }

    /**
     * Returns project events filtered by the dashboard query string.
     */
    @Override
    @GetMapping("/events")
    public ApiResponse<GitLabPageResponse<GitLabProjectEventResponse>> events(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @Valid @ModelAttribute GitLabEventQuery query
    ) {
        return ApiResponse.success(service.events(userId, workspaceId, query));
    }
}
