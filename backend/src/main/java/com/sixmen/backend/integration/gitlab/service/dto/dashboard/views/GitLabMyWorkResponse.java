package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;

/**
 * 내 차례 화면 한 장. 판정·정렬을 서버에서 마쳐 보내므로 클라이언트는 GitLab의 상태값 체계를
 * 알 필요가 없다.
 */
@Schema(description = "내 차례 — 호출자와 관련된 열린 Merge Request")
public record GitLabMyWorkResponse(

        @Schema(description = """
                지금 행동이 필요한 건수. `IN_PROGRESS`는 행동이 아니므로 제외한다.
                따라서 `items.size()`보다 작을 수 있다.
                """, example = "1")
        int actionableCount,

        @Schema(description = "역할별 관여 건수")
        GitLabMyWorkRoleCountsResponse roles,

        @Schema(description = """
                이유별 건수. **0인 항목도 모두 포함한다** — 클라이언트가 "정말 0인지"를 보여줄 수 있어야
                한다. 앞 네 개의 합이 `actionableCount`와 같고 `IN_PROGRESS`는 그 바깥이다.
                """, example = """
                {"CONFLICT":0,"REPLY_NEEDED":0,"REVIEW_REQUESTED":1,"READY_TO_MERGE":0,"IN_PROGRESS":0}""")
        Map<GitLabMyWorkReason, Integer> countsByReason,

        @Schema(description = """
                정렬 완료된 목록. reason 우선순위(CONFLICT → REPLY_NEEDED → REVIEW_REQUESTED →
                READY_TO_MERGE → IN_PROGRESS) → 같은 reason끼리는 `updatedAt` 오래된 순이다.
                클라이언트가 다시 정렬할 필요가 없다.
                """)
        List<GitLabMyWorkItemResponse> items,

        @Schema(description = """
                이번 조회에서 확인한 열린 MR 수 (호출자 관련 여부와 무관한 전체). draft 포함이다.
                """, example = "3")
        int openMergeRequestCount,

        @Schema(description = """
                프로젝트의 열린 MR 총 건수. GitLab이 `X-Total` 헤더를 주지 않으면 null이다.
                """, example = "3")
        Long openMergeRequestTotal,

        @Schema(description = """
                다음 페이지가 남아 열린 MR을 일부만 계산했으면 true. 이 팀 규모에서는 켜지지 않는다.
                """, example = "false")
        boolean truncated
) {
}
