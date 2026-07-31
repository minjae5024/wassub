package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "기여자 한 명의 활동량. 봇은 제외된 목록이다")
public record GitLabActivityContributorResponse(

        @Schema(description = "GitLab username. 집계 키다", example = "dutjddnr0916")
        String username,

        @Schema(description = """
                표시 이름. **봇 계정은 `****`로 마스킹돼 오지만** 이 목록에서 봇은 제외되므로
                여기에는 나타나지 않는다.
                """, example = "여성욱")
        String displayName,

        @Schema(description = "아바타 URL. 없으면 null")
        String avatarUrl,

        @Schema(description = """
                이 표본 안의 이벤트 수. **전체 활동량이 아니다** — `sampleSize` 기준의 상대적 크기로만
                읽어야 한다.
                """, example = "20")
        int eventCount,

        @Schema(description = """
                push 이벤트의 `commit_count` 합계. GitLab `/commits`가 `X-Total`을 주지 않아
                총 커밋 수는 이 방법으로만 셀 수 있고, 역시 표본 기준이다.
                """, example = "35")
        int pushedCommitCount
) {
}
