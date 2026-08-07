package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectSettingsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "GitLab Project Settings", description = "GitLab 프로젝트 MR 설정 조회 API")
@SecurityRequirement(name = "bearerAuth")
public interface GitLabProjectSettingsApi {

    @Operation(
            summary = "GitLab 프로젝트 MR 설정 조회",
            description = "머지 방식, squash 기본값, MR 템플릿, 머지 제약 옵션을 조회합니다. 변경은 제공하지 않습니다."
    )
    ApiResponse<GitLabProjectSettingsResponse> settings(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    );
}
