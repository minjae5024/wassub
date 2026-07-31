package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "프로젝트 기본 정보")
public record GitLabRepositoryProjectResponse(

        @Schema(description = "GitLab 프로젝트 id", example = "1373907")
        Long projectId,

        @Schema(description = "프로젝트 이름", example = "S15P11A502")
        String name,

        @Schema(description = "namespace를 포함한 경로", example = "s15-webmobile1-sub1/S15P11A502")
        String pathWithNamespace,

        @Schema(description = "프로젝트 설명. 없으면 null", example = "SSAFY 15기 자율 프로젝트")
        String description,

        @Schema(description = "기본 브랜치 이름", example = "main")
        String defaultBranch,

        @Schema(description = "공개 범위", example = "private")
        String visibility,

        @Schema(description = "아카이브된 프로젝트인가", example = "false")
        boolean archived,

        @Schema(description = "마지막 활동 시각")
        Instant lastActivityAt,

        @Schema(description = """
                GitLab 프로젝트 화면 링크. **다른 화면의 딥링크 조립에도 쓰는 값이다** — 클라이언트가
                받아서 보관한다.
                """)
        String webUrl
) {
}
