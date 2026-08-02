package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabTeamFlowResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "GitLab Views")
@SecurityRequirement(name = "bearerAuth")
public interface GitLabTeamFlowViewApi {

    @Operation(
            summary = "팀 리뷰 흐름 — 열린 Merge Request 전체의 상태 분포",
            description = """
                    열린 MR 전체를 상태별로 세어 반환한다. GitLab 호출은 MR 목록 1회뿐이다.
                    **호출자가 누구인지와 무관한 팀 전체 지표다** — "내 것"을 가리려면
                    `views/my-work`를 쓴다.

                    **draft는 활성 집계에서 제외한다.** `openCount`에는 포함되고 `draftCount`로 따로
                    알려주지만, `conflictedCount`·`commentedCount`·`mergeableCount`·
                    `reviewerAssignedCount`·`items`는 모두 draft를 뺀 활성 MR 기준이다.
                    작성자가 준비 중이라고 표시한 상태이므로 팀이 지금 처리할 대상이 아니다.

                    **판정 근거** — `views/my-work`와 같은 필드를 본다. 같은 MR 목록을 두 화면이 다르게
                    해석하면 "내 차례 1건"과 "충돌 0건"이 동시에 보인다.

                    | 지표 | 조건 |
                    |---|---|
                    | `conflictedCount` | `detailed_merge_status = "conflict"` |
                    | `commentedCount` | `user_notes_count > 0` |
                    | `mergeableCount` | `detailed_merge_status = "mergeable"` |
                    | `reviewerAssignedCount` | `reviewers`가 1명 이상 |

                    **`has_conflicts`를 쓰지 않는다.** 이 필드는 `merge_status`가 정확히
                    `cannot_be_merged`일 때만 true다. 대상 브랜치가 움직인 뒤의
                    `cannot_be_merged_recheck`·`checking` 구간에서는 실제로 충돌인 MR을 false로 보고하므로
                    `detailed_merge_status`를 본다.

                    **`blocking_discussions_resolved`를 쓰지 않는다.** 이 프로젝트는 인라인 diff 코멘트를
                    쓰지 않아 resolvable 스레드가 없고, 실측(2026-07-29) MR 73건 전부 `true`인 상수였다.
                    이 필드를 근거로 삼은 지표는 **항상 0이었다.**

                    **`commentedCount`는 "응답이 필요하다"는 뜻이 아니다.** 이미 답한 코멘트도 포함된다 —
                    GitLab이 "해결됨"을 주지 않기 때문이다. 화면 문구를 "미해결 코멘트로 막힘"으로 쓰면
                    틀린 말이 된다. "리뷰 코멘트 있음"이 정확하다.

                    **`mergeReadyPercentage`는 서버에서 반올림 완료**다.
                    `mergeableCount / (openCount - draftCount) * 100`이며 활성 MR이 0건이면 0이다.
                    100이 아니다 — 100%는 "전부 머지 가능"으로 읽혀 아무것도 없다는 사실을 가린다.

                    **`items`는 정렬 완료** — `createdAt` 오래된 순, draft 제외, 건수 제한 없음.
                    `updatedAt`이 아니라 `createdAt`으로 정렬한다: `updatedAt`은 라벨 변경·리베이스·승인
                    같은 시스템 이벤트로도 갱신되므로 오래 머지되지 않은 MR이 방금 갱신된 것처럼 보인다.
                    `createdAt`은 불변이라 재조회해도 순서가 튀지 않는다.
                    "정체"를 서버가 판정하지 않는다. 며칠부터 정체인지는 표시 정책이고, 경과 시간을 굳혀
                    보내면 화면을 열어둔 채로 시간이 지나도 값이 갱신되지 않는다. 따라서
                    **"오래된 순"이지 "문제가 있다"는 뜻이 아니다.**

                    **`items[].sha`는 `views/merge-requests/{iid}` 호출용 키다.** 카드를 펼칠 때
                    이 값을 `sha` 파라미터로 그대로 넘기면 리뷰 코멘트와 Jenkins CI 상태를 받는다.

                    **`openCount = 0`은 오류가 아니다** — "열린 MR이 없다"는 정상 응답이다.

                    **이 응답에 없는 것과 이유**
                    - 승인 여부·승인자: `/approvals`가 MR별 개별 호출이라 목록 조회에 포함하지 않는다.
                      실측(2026-07-29) 열린 MR은 전부 미승인이어서 배지로 쓸 값도 아니었다.
                    - 리뷰 코멘트 본문: 개수만 제공한다. 본문은 `views/merge-requests/{iid}?sha=`로
                      MR별로 조회한다 — 실측(2026-07-31) discussions 9건 중 8건이 시스템 노트라 필터가
                      필요하고, 화면도 카드를 펼칠 때만 본문을 쓴다.
                    - 파이프라인·CI 상태: MR **목록에는 오지 않는다.**
                      `views/merge-requests/{iid}?sha=`가 commit statuses로 조회한다.
                    - 리뷰까지 걸린 시간: 열린 MR만 보므로 완료 시각이 없다. 기간 리포트의 몫이다.
                    """
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200", description = "성공. **빈 결과 포함** — 0건은 오류가 아니다"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401", description = "access token 누락·만료"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403", description = "워크스페이스 멤버가 아님"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404", description = "워크스페이스 없음"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "GitLab 미연결, 또는 **PAT 만료 — 워크스페이스 OWNER의 rotate 필요**"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "429", description = "GitLab rate limit"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "502", description = "GitLab 응답 이상"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "503", description = "GitLab 인프라 장애")
    })
    ApiResponse<GitLabTeamFlowResponse> teamFlow(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    );
}
