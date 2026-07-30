package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "저장소 상태 — 브랜치와 언어 분포")
public record GitLabRepositoryStatsResponse(

        @Schema(description = "전체 브랜치 수", example = "11")
        int branchCount,

        @Schema(description = "보호 브랜치 수", example = "2")
        int protectedBranchCount,

        @Schema(description = """
                기본 브랜치에 이미 머지된 브랜치 수. 삭제 후보다.
                """, example = "3")
        int mergedBranchCount,

        @Schema(description = """
                마지막 커밋이 14일보다 오래된 브랜치 수. **기준은 서버가 정한다.**
                """, example = "1")
        int staleBranchCount,

        @Schema(description = """
                브랜치 목록. 보호 브랜치 → 기본 브랜치 → 이름 순으로 **정렬 완료**다.
                """)
        List<GitLabRepositoryBranchResponse> branches,

        @Schema(description = """
                언어 비율. 큰 순으로 **정렬 완료**다. 언어를 감지하지 못하면 빈 배열이다.
                """)
        List<GitLabRepositoryLanguageResponse> languages,

        @Schema(description = """
                브랜치가 한 페이지를 넘어 일부만 집계했으면 true. 이때 위 숫자들은 과소 집계다.
                실측 11개라 이 팀 규모에서는 켜지지 않는다.
                """, example = "false")
        boolean truncated
) {
}
