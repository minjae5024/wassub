package com.sixmen.backend.integration.gitlab.service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "GitLab 프로젝트 발견 후보")
public record ProjectCandidateResponse(
        @Schema(description = "GitLab 프로젝트 ID") long projectId,
        @Schema(description = "프로젝트 이름") String projectName,
        @Schema(description = "namespace ID") long namespaceId,
        @Schema(description = "namespace 전체 경로") String namespacePath,
        @Schema(description = "최근 활동 시각") Instant lastActivityAt,
        @Schema(description = "추천 점수 (정렬 용도, 자동 선택에는 사용하지 않음)") int score,
        @Schema(description = "항상 false. 사용자가 직접 선택해야 한다") boolean selected
) {}
