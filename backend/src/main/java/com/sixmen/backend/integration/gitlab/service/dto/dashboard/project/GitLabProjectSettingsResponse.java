package com.sixmen.backend.integration.gitlab.service.dto.dashboard.project;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 프로젝트의 Merge Request 관련 설정. 변경은 GitLab 설정 화면에서 한다.
 */
@Schema(description = "GitLab 프로젝트 MR 설정")
public record GitLabProjectSettingsResponse(
        @Schema(description = "GitLab 프로젝트 ID", example = "1373907")
        Long projectId,

        @Schema(description = "기본 브랜치", example = "main")
        String defaultBranch,

        @Schema(description = "프로젝트 GitLab 화면 URL")
        String webUrl,

        @Schema(description = "머지 방식", example = "merge")
        String mergeMethod,

        @Schema(description = "squash 기본값", example = "default_on")
        String squashOption,

        @Schema(description = "MR 설명 템플릿. 설정되지 않으면 null")
        String mergeRequestsTemplate,

        @Schema(description = "머지 후 source 브랜치 삭제 여부", example = "true")
        boolean removeSourceBranchAfterMerge,

        @Schema(description = "파이프라인 성공 시에만 머지 허용", example = "true")
        boolean onlyAllowMergeIfPipelineSucceeds,

        @Schema(description = "모든 스레드 해결 시에만 머지 허용", example = "true")
        boolean onlyAllowMergeIfAllDiscussionsAreResolved
) {
}
