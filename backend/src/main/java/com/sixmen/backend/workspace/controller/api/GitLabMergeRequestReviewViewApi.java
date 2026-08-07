package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMergeRequestReviewResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@Tag(name = "GitLab Views")
@SecurityRequirement(name = "bearerAuth")
public interface GitLabMergeRequestReviewViewApi {

    @Operation(
            summary = "MR 리뷰 상세 — 리뷰 코멘트와 Jenkins CI 상태",
            description = """
                    MR 카드를 펼쳤을 때 필요한 두 가지를 한 번에 준다. GitLab 호출은 2회이고 서로
                    독립이라 **동시에** 던진다.

                    **`sha`는 필수다.** `views/merge-requests`의 `items[].sha`를 그대로 넘긴다.
                    이 값을 받기 때문에 MR 단건 조회가 필요 없고, 두 호출 사이에 순차 의존이 없다.
                    누락하면 400이다.

                    **MR 메타데이터는 주지 않는다** — 제목·브랜치·작성자·리뷰어는
                    `views/merge-requests`가 이미 내려줬다. 중복해서 내리면 두 응답이 어긋날 수 있다.
                    MR 본문(`description`)이 필요하면 `gitlab/merge-requests/{iid}`를 쓴다.

                    **`discussions`는 시스템 노트를 걸러낸 평탄화 배열이다.**
                    실측(2026-07-31) MR 53의 discussion 9건 중 8건이 `assigned to @x`·
                    `added 3 commits`·`approved this merge request` 같은 시스템 노트였다.
                    걸르지 않으면 리뷰 코멘트가 노이즈에 묻히고 `items[].userNotesCount`와 개수가
                    어긋난다. GitLab의 discussions/notes 2단 구조를 그대로 내리지 않는다 —
                    이 프로젝트는 인라인 diff 코멘트를 쓰지 않아 묶을 스레드가 없다.
                    `createdAt` 오름차순으로 정렬되어 있다.

                    **`body`는 원문이다.** GitLab 마크다운이 그대로 들어 있으니 렌더링은 프론트가 한다.

                    **`ciStatuses`는 `name`별 최신 1건만 담는다.** 같은 잡을 재실행하면 GitLab이
                    레코드를 누적하므로, 걸르지 않으면 `jenkins-build`가 success와 failed로 동시에
                    보인다. 대표 상태(하나라도 실패면 실패 등) 판정은 서버가 하지 않는다 —
                    표시 정책이다.

                    **`ciStatuses`가 빈 배열인 것은 실패가 아니다.** 실측(2026-07-31) Jenkins는
                    빌드 **완료 시점만** 상태를 올린다(`started_at`이 null). 방금 커밋을 푸시한 MR은
                    아직 status가 없어 빈 배열로 온다. "빌드 대기 / 정보 없음"으로 표시한다.

                    **`sha`는 목록 조회 시점의 값이다.** 그 사이 새 커밋이 푸시되면 한 세대 전 커밋의
                    CI 상태를 보게 된다. 목록을 다시 부르면 해소된다.

                    **이 응답에 없는 것과 이유**
                    - 승인자 목록: `approved this merge request`는 시스템 노트라 걸러진다.
                      승인 이력이 필요하면 `/approvals`를 별도로 붙여야 한다.
                    - `pipelineId`: 화면 링크는 `targetUrl`로 충분하다.
                    """
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200", description = "성공. **빈 배열 포함** — 0건은 오류가 아니다"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400", description = "`sha` 누락"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401", description = "access token 누락·만료"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403", description = "워크스페이스 멤버가 아님"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404", description = "워크스페이스 없음, 또는 MR·SHA 없음"),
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
    ApiResponse<GitLabMergeRequestReviewResponse> review(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable @Min(1) long iid,
            @RequestParam @NotBlank String sha
    );
}
