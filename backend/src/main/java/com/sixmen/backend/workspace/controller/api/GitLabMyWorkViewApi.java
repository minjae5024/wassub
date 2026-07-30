package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(
        name = "GitLab Views",
        description = """
                화면용으로 조립된 조회 API. **프론트엔드는 기본으로 이 그룹을 사용한다.**

                `GitLab ... Dashboard` 그룹은 GitLab 응답을 거의 그대로 반환하므로 호출자가 배지 판정·
                뷰어 비교를 직접 해야 한다. 이 그룹은 서버가 그것을 마쳐 보낸다.
                """
)
@SecurityRequirement(name = "bearerAuth")
public interface GitLabMyWorkViewApi {

    @Operation(
            summary = "내 차례 — 호출자와 관련된 열린 Merge Request",
            description = """
                    호출자가 **작성자이거나 리뷰어·담당자로 지정된** 열린 MR을 이유별로 분류해 반환한다.
                    GitLab 호출은 MR 목록 1회뿐이다.

                    **reason 판정 규칙** (호출자가 작성자인 MR은 아래 순서로 하나만 선택)

                    | reason | 조건 |
                    |---|---|
                    | `CONFLICT` | `detailed_merge_status = "conflict"` |
                    | `REPLY_NEEDED` | `user_notes_count > 0` |
                    | `READY_TO_MERGE` | `detailed_merge_status = "mergeable"` |
                    | `IN_PROGRESS` | 위 어디에도 걸리지 않음 |

                    남의 MR은 `REVIEW_REQUESTED`만 붙는다 — 어느 쪽이든 호출자의 행동은 "리뷰하러 간다"로
                    같기 때문이다.

                    **`has_conflicts`를 쓰지 않는다.** 이 필드는 `merge_status`가 정확히
                    `cannot_be_merged`일 때만 true다. 대상 브랜치가 움직인 뒤의
                    `cannot_be_merged_recheck`·`checking` 구간에서는 실제로 충돌인 MR을 false로 보고하므로
                    `detailed_merge_status`를 본다.

                    **`IN_PROGRESS`는 행동이 아니다.** `unchecked`·`checking`처럼 GitLab이 아직 머지 상태를
                    판정하지 못한 MR이다. `actionableCount`에는 넣지 않지만 **`items`에는 남긴다** —
                    버리면 화면에서 MR이 조용히 사라진다. 잠시 후 다시 호출하면 확정된 값이 온다.

                    **제외 대상**: `draft = true`인 MR.

                    **정렬 완료** — reason 우선순위 → 같은 reason끼리는 `updatedAt` 오래된 순.
                    클라이언트가 다시 정렬할 필요가 없다.

                    **`actionableCount = 0`은 오류가 아니다** — "지금 처리할 것이 없다"는 정상 응답이다.
                    이때 `roles`를 함께 보면 열린 MR이 없어서인지, 있는데 관여하지 않아서인지,
                    관여했지만 할 일이 없어서인지 구분할 수 있다.

                    **이 응답에 없는 것과 이유**
                    - Jira 키: 제목에서 뽑아야 하는데 프로젝트 키가 서버 설정에 없다. `title`을 내리므로
                      클라이언트가 추출한다.
                    - 리뷰 코멘트 본문: 개수(`userNotesCount`)만 제공한다. 본문은 GitLab discussions를
                      MR마다 따로 호출해야 한다.
                    - 승인 여부: `/approvals`가 MR별 개별 호출이라 목록 조회에 포함하지 않는다.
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
    ApiResponse<GitLabMyWorkResponse> myWork(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    );
}
