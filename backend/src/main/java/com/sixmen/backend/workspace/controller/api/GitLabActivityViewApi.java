package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "GitLab Views")
@SecurityRequirement(name = "bearerAuth")
public interface GitLabActivityViewApi {

    @Operation(
            summary = "활동 추이와 팀원",
            description = """
                    최근 이벤트로 활동 추이·기여자·액션 분포를 집계하고, 봇을 제외한 멤버 목록을 함께
                    반환한다. GitLab 호출은 **이벤트 1회 + 멤버 1회**다.

                    두 블록을 한 응답에 담는 이유: 멤버별 `eventCount`가 이벤트 표본을 필요로 하고 봇
                    판정을 두 블록이 공유한다. 나누면 이벤트를 두 번 부르거나 활동량을 포기해야 한다.

                    **⚠️ 이벤트는 전량이 아니라 표본이다.** 최근 100건만 본다. 실측(2026-07-28) 전체
                    530건으로 27페이지이고, 활동 추이는 최근 14일만 보므로 전량이 불필요하다.
                    `sampleSize`·`totalCount`를 함께 내리므로 **화면에 "최근 N건 기준"을 반드시 표시해야
                    숫자가 정직하다.**

                    표본이라는 사실이 값의 의미를 바꾼다:
                    - `contributors[].eventCount`는 **활동량이 아니라 표본 내 점유율**이다. 팀이 활발하면
                      개인의 숫자가 줄어든다 — 덜 일한 게 아니라 표본에 덜 들어간 것이다.
                    - `members[].eventCount = 0`은 "활동이 없다"가 아니라 **"이 표본에 없다"**는 뜻이다.
                    - `pushedCommitCount`도 표본 기준이다. GitLab `/commits`가 `X-Total`을 주지 않아
                      총 커밋 수는 이벤트의 `push_data.commit_count` 합으로만 셀 수 있다.

                    **봇을 제외한다.** PAT를 발급할 때마다 GitLab이 `project_{id}_bot_...` 계정을 만들어
                    프로젝트에 추가한다. 실측 멤버 14명 중 **8명이 봇**이었고, 걸러내지 않으면 봇이
                    팀원으로 보인다. `botCount`로 숫자만 알린다.

                    판정 기준은 **username 패턴(`^project_\\d+_bot`)**이며 멤버와 이벤트에 같은 기준을
                    적용한다. 봇의 `joined` 이벤트는 실측에서 **`name`만 `****`로 가려지고 `username`은
                    그대로 왔다** — username 존재 여부로는 걸러지지 않는다. `name`이 `****`인지 보는
                    방식은 쓰지 않는다. 마스킹은 GitLab의 표시 정책이라 언제든 바뀔 수 있다.

                    **`viewer`는 서버가 판정한다** — 클라이언트가 id를 비교하지 않는다. 호출자의 GitLab
                    신원은 로그인 때 저장한 DB 값에서 읽는다. 대시보드가 봇 PAT로 GitLab을 부르므로
                    (ADR-0007) GitLab에 물으면 봇이 답한다.

                    **`dailyCounts`는 활동이 없는 날도 0으로 포함**해 날짜가 연속이다 — 클라이언트가 빈
                    날을 채우지 않아도 그래프의 가로축이 고르다. 최근 14일, 오래된 날이 먼저다.
                    날짜는 **`Asia/Seoul` 기준으로 잘랐다** — GitLab이 주는 시각은 UTC라 그대로 자르면
                    하루가 어긋난다.

                    **정렬·길이 제한 완료** — `contributors`는 이벤트 많은 순 최대 8명, `byAction`은
                    많은 순 최대 6종이다. 클라이언트가 다시 정렬하거나 자르지 않아도 된다.

                    **이 응답에 없는 것과 이유**
                    - 개인별 "내 활동" 지표: 표본 기준이라 해석할 수 없는 숫자다. 개인 화면은
                      `views/my-work`가 담당한다.
                    - 이벤트 원문·대상 제목: 이 화면은 집계다. 원본이 필요하면 `/events`를 쓴다.
                    - 커밋 총량의 정확한 값: 위 `pushedCommitCount` 설명 참조.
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
    ApiResponse<GitLabActivityResponse> activity(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    );
}
