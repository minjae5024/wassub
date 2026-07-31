package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 활동·팀원 화면 한 장. 이벤트와 멤버를 한 엔드포인트에 담는 이유는 두 블록이 같은 이벤트 표본을
 * 공유하기 때문이다 — 나누면 이벤트를 두 번 부르거나 멤버별 활동량을 포기해야 한다.
 */
@Schema(description = "활동 추이와 팀원 — 이벤트 표본 1회로 조립한다")
public record GitLabActivityResponse(

        @Schema(description = """
                날짜별 이벤트 수. 최근 14일치이며 **활동이 없는 날도 0으로 포함**해 날짜가 연속이다 —
                클라이언트가 빈 날을 채우지 않아도 그래프의 가로축이 고르다. 오래된 날이 먼저다.
                """)
        List<GitLabActivityDailyCountResponse> dailyCounts,

        @Schema(description = """
                기여자별 활동량. 이벤트 수 많은 순으로 **정렬 완료**이며 **봇은 제외**했다.
                """)
        List<GitLabActivityContributorResponse> contributors,

        @Schema(description = "액션 종류별 건수. 많은 순으로 정렬 완료")
        List<GitLabActivityActionCountResponse> byAction,

        @Schema(description = """
                이번 조회에서 본 이벤트 수. **위 집계는 전량이 아니라 이 표본 기준이다** —
                화면에 "최근 N건 기준"을 반드시 표시해야 숫자가 정직하다.
                """, example = "100")
        int sampleSize,

        @Schema(description = """
                프로젝트의 전체 이벤트 수. GitLab이 `X-Total` 헤더를 주지 않으면 null이다.
                실측(2026-07-28) 530건이었고 표본은 100건이므로 **차이가 크다.**
                """, example = "530")
        Long totalCount,

        @Schema(description = """
                봇을 제외한 프로젝트 멤버. `eventCount`는 위 표본 기준이고 `viewer`는 서버가 판정한다.
                """)
        List<GitLabActivityMemberResponse> members,

        @Schema(description = """
                제외된 봇 계정 수. PAT를 발급할 때마다 GitLab이 `project_{id}_bot_...` 계정을 만들어
                프로젝트에 추가한다. 실측(2026-07-28) 멤버 14명 중 **8명이 봇**이었다.
                목록에 넣지 않고 이 숫자로만 알린다.
                """, example = "8")
        int botCount
) {
}
