package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "브랜치 하나")
public record GitLabRepositoryBranchResponse(

        @Schema(description = "브랜치 이름", example = "develop")
        String name,

        @Schema(description = "보호 브랜치인가", example = "true")
        boolean protectedBranch,

        @Schema(description = "기본 브랜치인가", example = "false")
        boolean defaultBranch,

        @Schema(description = "기본 브랜치에 이미 머지됐는가. 정리 후보를 고르는 근거다", example = "false")
        boolean merged,

        @Schema(description = "Developer 역할이 push할 수 있는가", example = "false")
        boolean developersCanPush,

        @Schema(description = "Developer 역할이 merge할 수 있는가", example = "false")
        boolean developersCanMerge,

        @Schema(description = """
                마지막 커밋 시각. 없으면 null이고 이때 `stale` 판정에서 제외된다.
                """)
        Instant lastCommitAt,

        @Schema(description = """
                마지막 커밋이 14일보다 오래됐으면 true. **기준은 서버가 정한다.**
                `lastCommitAt`이 없으면 false다 — 모르는 것을 "방치"로 단정하지 않는다.
                """, example = "false")
        boolean stale,

        @Schema(description = "GitLab 브랜치 화면 링크. 조립하지 말고 이 값을 그대로 쓴다")
        String webUrl
) {
}
