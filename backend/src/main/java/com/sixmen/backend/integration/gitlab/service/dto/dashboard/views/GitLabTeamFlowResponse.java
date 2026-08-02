package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 팀 리뷰 흐름 한 장. 열린 MR 목록 1회로 조립하며 판정 근거는 `views/my-work`와 같다 —
 * 같은 데이터를 두 화면이 다르게 해석하지 않도록 규칙을 한 곳에 둔다.
 */
@Schema(description = "팀 리뷰 흐름 — 열린 Merge Request 전체의 상태 분포")
public record GitLabTeamFlowResponse(

        @Schema(description = """
                이번 조회에서 확인한 열린 MR 수. draft 포함이다.
                """, example = "5")
        int openCount,

        @Schema(description = """
                `draft = true`인 MR 수. **아래 지표들은 draft를 제외하고 센다** — 작성자가 준비 중이라고
                표시한 상태이므로 팀이 지금 처리할 대상이 아니다.
                """, example = "0")
        int draftCount,

        @Schema(description = """
                `detailed_merge_status = "conflict"`인 활성 MR 수.

                **`has_conflicts`를 쓰지 않는다.** 이 필드는 `merge_status`가 정확히
                `cannot_be_merged`일 때만 true라서 대상 브랜치가 움직인 뒤의
                `cannot_be_merged_recheck`·`checking` 구간에서 실제로 충돌인 MR을 false로 보고한다.
                """, example = "2")
        int conflictedCount,

        @Schema(description = """
                사람이 남긴 코멘트가 1건 이상인 활성 MR 수 (`user_notes_count > 0`).

                **`blocking_discussions_resolved`를 쓰지 않는다.** 이 프로젝트는 인라인 diff 코멘트를
                쓰지 않아 resolvable 스레드가 없고, 실측(2026-07-29) MR 73건 전부 `true`인 상수였다.

                **"응답이 필요하다"는 뜻은 아니다** — 이미 답한 코멘트도 포함된다. GitLab이 "해결됨"을
                주지 않기 때문이며, 응답 여부를 판정하려면 MR마다 discussions 조회가 필요하다.
                """, example = "1")
        int commentedCount,

        @Schema(description = """
                `detailed_merge_status = "mergeable"`인 활성 MR 수.
                """, example = "1")
        int mergeableCount,

        @Schema(description = """
                리뷰어가 1명 이상 지정된 활성 MR 수. 리뷰가 **끝났는지는 알 수 없다** —
                승인 여부는 `/approvals`를 MR마다 따로 불러야 한다.
                """, example = "3")
        int reviewerAssignedCount,

        @Schema(description = """
                머지 준비율. `mergeableCount / (openCount - draftCount) * 100`을 **서버에서 반올림 완료**
                했다. 활성 MR이 0건이면 0이다 (0으로 나누지 않는다).
                """, example = "20")
        int mergeReadyPercentage,

        @Schema(description = """
                열린 활성 MR **전체**. `createdAt` 오래된 순으로 **정렬 완료**이며 draft는 제외한다
                (건수는 `draftCount`로 확인한다). 건수 제한이 없다.

                **`updatedAt`이 아니라 `createdAt`으로 정렬한다.** `updatedAt`은 라벨 변경·리베이스·승인
                같은 시스템 이벤트로도 갱신되므로 오래 머지되지 않은 MR이 방금 갱신된 것처럼 보인다.
                `createdAt`은 불변이라 재조회해도 순서가 튀지 않는다.

                "정체"라는 판정이 아니라 "오래된 순"이라는 뜻이다 — 며칠부터 정체인지는 표시 정책이다.
                """)
        List<GitLabTeamFlowItemResponse> items,

        @Schema(description = """
                프로젝트의 열린 MR 총 건수. GitLab이 `X-Total` 헤더를 주지 않으면 null이다.
                """, example = "5")
        Long openMergeRequestTotal,

        @Schema(description = """
                다음 페이지가 남아 열린 MR을 일부만 집계했으면 true. 이때 위 숫자들은 과소 집계다.
                이 팀 규모(실측 최대 5건)에서는 켜지지 않는다.
                """, example = "false")
        boolean truncated
) {
}
