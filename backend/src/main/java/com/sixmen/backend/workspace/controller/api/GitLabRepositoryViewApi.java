package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryViewResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "GitLab Views")
@SecurityRequirement(name = "bearerAuth")
public interface GitLabRepositoryViewApi {

    @Operation(
            summary = "저장소 상태와 설정 점검",
            description = """
                    프로젝트 정보·브랜치·언어 분포·설정 점검을 한 번에 반환한다. GitLab 호출은
                    **프로젝트·언어·브랜치·보호브랜치·설정·PAT 6회**다.

                    세 블록을 함께 담는 이유: 설정 점검이 프로젝트(`visibility`·`archived`)와
                    브랜치(기본·develop 보호 여부)를 판정 근거로 쓴다. 나누면 같은 데이터를 두 번 부른다.

                    **이 응답은 거의 변하지 않는다.** 브랜치·설정은 MR 상태와 달리 분 단위로 움직이지
                    않으므로 클라이언트가 새로고침에서 제외하고 캐시해도 된다. `views/merge-requests`와
                    엔드포인트를 나눈 이유가 이것이다.

                    **⚠️ `settingsHealth`는 null일 수 있다.** MR 설정과 PAT 상태는 권한에 따라
                    실패한다(PAT 조회는 워크스페이스 OWNER 전용이라 **403**). 그때 이 블록만 null로 두고
                    `project`·`repository`는 정상 반환한다 — **화면 전체를 막지 않는다.** 클라이언트는
                    null이면 이 섹션만 "확인 불가"로 표시하면 된다. null이 아니면 항목이 항상 9개다.

                    **설정 점검 항목** — `key`로 내리고 한국어 문구는 클라이언트가 매핑한다.

                    | key | 통과 조건 |
                    |---|---|
                    | `DEFAULT_BRANCH_PROTECTED` | 기본 브랜치가 보호됨 |
                    | `DEVELOP_BRANCH_PROTECTED` | develop이 보호됨. **없으면 통과** |
                    | `PROTECTED_BRANCH_RULES` | 보호 브랜치 규칙이 1개 이상 |
                    | `PRIVATE_VISIBILITY` | `visibility = "private"` |
                    | `NOT_ARCHIVED` | 아카이브되지 않음 |
                    | `ACCESS_TOKEN_HEALTHY` | PAT 활성 + 만료 7일 초과 |
                    | `MR_TEMPLATE` | MR 설명 템플릿이 있음 |
                    | `DISCUSSIONS_MUST_RESOLVE` | 모든 스레드 해결 후 머지 옵션이 켜짐 |
                    | `REMOVE_SOURCE_BRANCH` | 머지 후 source 브랜치 삭제 옵션이 켜짐 |

                    `DEVELOP_BRANCH_PROTECTED`가 develop 없음을 통과로 두는 이유: 이 팀의 브랜치 전략이
                    아닐 수 있고, 없음을 실패로 두면 고칠 수 없는 경고가 계속 남는다.

                    **`DISCUSSIONS_MUST_RESOLVE`가 통과여도 실질 효과가 없을 수 있다.** 이 옵션은
                    *resolvable* 스레드에만 작용하고 resolvable은 인라인 diff 코멘트에서만 생긴다.
                    실측(2026-07-29) 이 팀은 MR 전체 코멘트만 쓰고 인라인 코멘트가 0개였다 — 옵션이
                    켜져 있어도 머지를 막지 않는다. 화면에서 "통과"로만 표시하면 오해를 준다.

                    **`stale` 판정은 서버가 한다** — 마지막 커밋이 14일 초과. `lastCommitAt`이 없으면
                    false다. 모르는 것을 "방치"로 단정하지 않는다.

                    **정렬 완료** — `branches`는 보호 → 기본 → 이름 순, `languages`는 비율 큰 순,
                    `settingsHealth`는 위 표 순서다. 클라이언트가 다시 정렬하지 않아도 된다.

                    **언어 비율은 반올림하지 않는다.** GitLab이 준 값 그대로이며 합이 정확히 100이
                    아닐 수 있다.

                    **이 응답에 없는 것과 이유**
                    - 브랜치가 기본 브랜치보다 몇 커밋 뒤처졌는지: GitLab `/commits`가 `X-Total`을 주지
                      않고 `/repository/compare`는 전체 diff 본문을 담아(실측 수백 KB) 개수를 셀 수 없다.
                      마지막 커밋 시각으로 대체하면 오래전에 갈라진 브랜치에 최근 커밋 하나를 더한 경우
                      "최신"으로 보인다 — 틀린 숫자를 보여주는 것보다 보여주지 않는 편이 낫다.
                    - 커밋 수·저장소 용량: 위와 같은 이유로 셀 수 없다.
                    - 설정 변경: 이 API는 조회 전용이다. PAT로 변경하면 GitLab 기록에 봇 계정의 행동으로
                      남는다.
                    """
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "성공. **`settingsHealth`가 null인 부분 실패 포함** — 오류가 아니다"),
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
    ApiResponse<GitLabRepositoryViewResponse> repository(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    );
}
