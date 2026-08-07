package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "설정 점검 항목 하나")
public record GitLabSettingsCheckResponse(

        @Schema(description = """
                점검 항목. 한국어 문구는 클라이언트가 이 값으로 매핑한다 — 서버는 판정만 내린다.
                """)
        GitLabSettingsCheckKey key,

        @Schema(description = "통과 여부", example = "false")
        boolean ok,

        @Schema(description = """
                판정 근거가 된 실제 값. 없으면 null이다 — 예: 기본 브랜치를 찾지 못했거나 MR 템플릿이
                없을 때. 화면에 그대로 보여주기 위한 값이며 형식은 항목마다 다르다.
                """, example = "main")
        String value
) {
}
