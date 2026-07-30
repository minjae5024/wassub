package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenResponse;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenRotateResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "Workspace GitLab Access Token", description = "GitLab PAT 관리 API")
public interface GitLabAccessTokenApi {

    @Operation(summary = "GitLab PAT 상태 조회", description = "워크스페이스에 연동된 GitLab PAT 상태를 조회합니다.")
    ApiResponse<GitLabAccessTokenResponse> getStatus(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    );

    @Operation(summary = "GitLab PAT 수동 rotate", description = "OWNER 권한으로 GitLab PAT를 rotate합니다.")
    ApiResponse<GitLabAccessTokenRotateResponse> rotate(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    );
}
