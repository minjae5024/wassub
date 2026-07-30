package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.controller.dto.GitLabBranchQuery;
import com.sixmen.backend.workspace.controller.dto.GitLabCommitQuery;
import com.sixmen.backend.workspace.controller.dto.GitLabCommitStatusQuery;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabFileChangeResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabBranchResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitStatusResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabProtectedBranchResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@Tag(name = "GitLab Repository Dashboard", description = "GitLab 저장소 대시보드 조회 API")
@SecurityRequirement(name = "bearerAuth")
public interface GitLabRepositoryDashboardApi {

    @Operation(summary = "GitLab 커밋 목록 조회")
    ApiResponse<GitLabPageResponse<GitLabCommitResponse>> commits(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @Valid @ModelAttribute GitLabCommitQuery query
    );

    @Operation(summary = "GitLab 커밋 상세 조회")
    ApiResponse<GitLabCommitDetailResponse> detail(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable String sha
    );

    @Operation(summary = "GitLab 커밋 diff 조회")
    ApiResponse<List<GitLabFileChangeResponse>> diff(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable String sha
    );

    @Operation(summary = "GitLab 커밋 연결 MR 조회")
    ApiResponse<List<GitLabMergeRequestResponse>> mergeRequests(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable String sha
    );

    @Operation(summary = "GitLab 커밋 상태 조회")
    ApiResponse<GitLabPageResponse<GitLabCommitStatusResponse>> statuses(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable String sha,
            @Valid @ModelAttribute GitLabCommitStatusQuery query
    );

    @Operation(summary = "GitLab 브랜치 조회")
    ApiResponse<GitLabPageResponse<GitLabBranchResponse>> branches(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @Valid @ModelAttribute GitLabBranchQuery query
    );

    @Operation(summary = "GitLab 보호 브랜치 조회")
    ApiResponse<List<GitLabProtectedBranchResponse>> protectedBranches(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @RequestParam(required = false) String search
    );
}
