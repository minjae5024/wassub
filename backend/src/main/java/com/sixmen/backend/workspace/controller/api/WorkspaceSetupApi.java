package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.response.ErrorResponse;
import com.sixmen.backend.integration.gitlab.service.dto.ProjectCandidateResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@Tag(name = "Workspace Setup", description = "워크스페이스 생성용 GitLab 프로젝트 발견 API")
public interface WorkspaceSetupApi {
    @Operation(summary = "GitLab 프로젝트 후보 조회", description = "setup ticket 소유자(JWT userId)를 확인하고, ticket에 연결된 GitLab access token으로 "
            + "Maintainer 권한을 가진 프로젝트 후보 목록을 점수순으로 반환한다. ticket은 로그인 시 워크스페이스가 없는 사용자에게 "
            + "/auth/callback?code=...&setupTicket=... 형태로 발급된다. 프로젝트는 자동 선택되지 않는다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProjectCandidateResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "ticket이 무효하거나 다른 사용자 소유인 경우", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirement(name = "bearerAuth")
    ApiResponse<List<ProjectCandidateResponse>> projects(@AuthenticationPrincipal Long userId,
                                                         @Parameter(description = "GitLab 콜백에서 발급된 setup ticket") String ticket);
}
