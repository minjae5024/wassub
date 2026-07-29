package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.controller.dto.GitLabMergeRequestQuery;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestChangesResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "GitLab Merge Request Dashboard", description = "GitLab Merge Request 대시보드 조회 API")
@SecurityRequirement(name = "bearerAuth")
public interface GitLabMergeRequestDashboardApi {

    @Operation(summary = "GitLab Merge Request 목록 조회")
    ApiResponse<GitLabPageResponse<GitLabMergeRequestResponse>> list(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @Valid @ModelAttribute GitLabMergeRequestQuery query
    );

    @Operation(summary = "GitLab Merge Request 상세 조회")
    ApiResponse<GitLabMergeRequestDetailResponse> detail(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable @Min(1) long iid
    );

    @Operation(summary = "GitLab Merge Request 변경 파일 조회")
    ApiResponse<GitLabMergeRequestChangesResponse> changes(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable @Min(1) long iid
    );
}
