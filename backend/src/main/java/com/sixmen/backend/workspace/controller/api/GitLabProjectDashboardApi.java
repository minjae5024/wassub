package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.response.ErrorResponse;
import com.sixmen.backend.workspace.controller.dto.GitLabEventQuery;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabLanguageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabMemberResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectEventResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "GitLab Project Dashboard", description = "GitLab 프로젝트 대시보드 조회 API")
@SecurityRequirement(name = "bearerAuth")
public interface GitLabProjectDashboardApi {

    @Operation(summary = "GitLab 프로젝트 요약 조회")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ApiResponse<GitLabProjectResponse> project(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    );

    @Operation(summary = "GitLab 프로젝트 언어 비율 조회")
    ApiResponse<List<GitLabLanguageResponse>> languages(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    );

    @Operation(summary = "GitLab 프로젝트 멤버 조회")
    ApiResponse<GitLabPageResponse<GitLabMemberResponse>> members(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    );

    @Operation(summary = "GitLab 프로젝트 이벤트 조회")
    ApiResponse<GitLabPageResponse<GitLabProjectEventResponse>> events(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @Valid @ModelAttribute GitLabEventQuery query
    );
}
