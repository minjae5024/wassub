package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.controller.api.GitLabMergeRequestDashboardApi;
import com.sixmen.backend.workspace.controller.dto.GitLabMergeRequestQuery;
import com.sixmen.backend.integration.gitlab.service.GitLabMergeRequestDashboardService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestChangesResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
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
public class GitLabMergeRequestDashboardController implements GitLabMergeRequestDashboardApi {

    private final GitLabMergeRequestDashboardService service;

    /**
     * Returns merge requests filtered for the workspace dashboard.
     */
    @Override
    @GetMapping("/merge-requests")
    public ApiResponse<GitLabPageResponse<GitLabMergeRequestResponse>> list(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @Valid @ModelAttribute GitLabMergeRequestQuery query
    ) {
        return ApiResponse.success(service.list(userId, workspaceId, query));
    }

    /**
     * Returns merge request detail for the given project-local iid.
     */
    @Override
    @GetMapping("/merge-requests/{iid}")
    public ApiResponse<GitLabMergeRequestDetailResponse> detail(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable @Min(1) long iid
    ) {
        return ApiResponse.success(service.detail(userId, workspaceId, iid));
    }

    /**
     * Returns merge request changes for the given project-local iid.
     */
    @Override
    @GetMapping("/merge-requests/{iid}/changes")
    public ApiResponse<GitLabMergeRequestChangesResponse> changes(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable @Min(1) long iid
    ) {
        return ApiResponse.success(service.changes(userId, workspaceId, iid));
    }
}
