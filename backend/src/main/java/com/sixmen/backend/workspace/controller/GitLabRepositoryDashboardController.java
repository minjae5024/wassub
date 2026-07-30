package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.controller.api.GitLabRepositoryDashboardApi;
import com.sixmen.backend.workspace.controller.dto.GitLabBranchQuery;
import com.sixmen.backend.workspace.controller.dto.GitLabCommitQuery;
import com.sixmen.backend.workspace.controller.dto.GitLabCommitStatusQuery;
import com.sixmen.backend.integration.gitlab.service.GitLabRepositoryDashboardService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabFileChangeResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabBranchResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitStatusResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabProtectedBranchResponse;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/gitlab")
public class GitLabRepositoryDashboardController implements GitLabRepositoryDashboardApi {

    private final GitLabRepositoryDashboardService service;

    /**
     * Returns repository commits filtered for the workspace dashboard.
     */
    @Override
    @GetMapping("/commits")
    public ApiResponse<GitLabPageResponse<GitLabCommitResponse>> commits(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @Valid @ModelAttribute GitLabCommitQuery query
    ) {
        return ApiResponse.success(service.commits(userId, workspaceId, query));
    }

    /**
     * Returns commit detail for the given sha.
     */
    @Override
    @GetMapping("/commits/{sha}")
    public ApiResponse<GitLabCommitDetailResponse> detail(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable String sha
    ) {
        return ApiResponse.success(service.detail(userId, workspaceId, sha));
    }

    /**
     * Returns the file diff for the given commit sha.
     */
    @Override
    @GetMapping("/commits/{sha}/diff")
    public ApiResponse<List<GitLabFileChangeResponse>> diff(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable String sha
    ) {
        return ApiResponse.success(service.diff(userId, workspaceId, sha));
    }

    /**
     * Returns merge requests connected to the given commit sha.
     */
    @Override
    @GetMapping("/commits/{sha}/merge-requests")
    public ApiResponse<List<GitLabMergeRequestResponse>> mergeRequests(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable String sha
    ) {
        return ApiResponse.success(service.mergeRequests(userId, workspaceId, sha));
    }

    /**
     * Returns commit statuses for the given sha filtered by query string.
     */
    @Override
    @GetMapping("/commits/{sha}/statuses")
    public ApiResponse<GitLabPageResponse<GitLabCommitStatusResponse>> statuses(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable String sha,
            @Valid @ModelAttribute GitLabCommitStatusQuery query
    ) {
        return ApiResponse.success(service.statuses(userId, workspaceId, sha, query));
    }

    /**
     * Returns repository branches filtered by query string.
     */
    @Override
    @GetMapping("/branches")
    public ApiResponse<GitLabPageResponse<GitLabBranchResponse>> branches(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @Valid @ModelAttribute GitLabBranchQuery query
    ) {
        return ApiResponse.success(service.branches(userId, workspaceId, query));
    }

    /**
     * Returns protected branches filtered by search text.
     */
    @Override
    @GetMapping("/protected-branches")
    public ApiResponse<List<GitLabProtectedBranchResponse>> protectedBranches(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @RequestParam(required = false) String search
    ) {
        return ApiResponse.success(service.protectedBranches(userId, workspaceId, search));
    }
}
