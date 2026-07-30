package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "언어 비율 하나")
public record GitLabRepositoryLanguageResponse(

        @Schema(description = "언어 이름", example = "Java")
        String name,

        @Schema(description = """
                비율(%). GitLab이 준 값을 그대로 담는다 — 반올림하지 않는다. 합이 정확히 100이
                아닐 수 있다. 큰 순으로 정렬돼 있다.
                """, example = "63.6")
        double percentage
) {
}
