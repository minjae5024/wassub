package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

@Schema(description = "하루치 이벤트 수")
public record GitLabActivityDailyCountResponse(

        @Schema(description = """
                날짜(`yyyy-MM-dd`). **`Asia/Seoul` 기준으로 자른 값**이다 — GitLab이 주는 시각은 UTC라
                그대로 자르면 한국 시간과 하루가 어긋난다.
                """, example = "2026-07-28")
        LocalDate date,

        @Schema(description = "그날의 이벤트 수. 활동이 없는 날도 0으로 포함한다", example = "12")
        int count
) {
}
