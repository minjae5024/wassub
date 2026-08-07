package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "액션 종류별 이벤트 수")
public record GitLabActivityActionCountResponse(

        @Schema(description = """
                GitLab의 `action_name` 원본값. 한국어 라벨은 클라이언트가 매핑한다.
                값 집합이 고정돼 있지 않아 enum으로 두지 않는다 — GitLab이 새 액션을 추가하면
                그대로 나타난다. 값이 없으면 `unknown`이다.
                """, example = "pushed to")
        String action,

        @Schema(description = "이 표본 안의 건수. 많은 순으로 정렬돼 있다", example = "40")
        int count
) {
}
