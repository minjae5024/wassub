package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "가장 오래 멈춰 있는 MR 하나")
public record GitLabTeamFlowBottleneckResponse(

        @Schema(description = "프로젝트 내부 MR 번호(iid). GitLab 전역 id가 아니다", example = "73")
        Long iid,

        @Schema(description = "MR 제목", example = "[S15P11A502-132] 팀 기반 Notion 연결 공유")
        String title,

        @Schema(description = "GitLab MR 화면 링크. 조립하지 말고 이 값을 그대로 쓴다")
        String webUrl,

        @Schema(description = """
                MR 최종 갱신 시각. 정체 시간을 계산하는 기준이며 이 목록의 정렬 기준이다.
                경과 시간 문구는 클라이언트가 만든다 — 서버가 "3일"처럼 굳혀 보내면 화면을 열어둔
                채로 시간이 지나도 값이 갱신되지 않는다.
                """)
        Instant updatedAt
) {
}
