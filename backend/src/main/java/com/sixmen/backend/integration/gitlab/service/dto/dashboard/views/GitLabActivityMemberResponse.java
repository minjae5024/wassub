package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "프로젝트 멤버 한 명. 봇은 제외된 목록이다")
public record GitLabActivityMemberResponse(

        @Schema(description = "GitLab 사용자 id", example = "29958")
        Long providerUserId,

        @Schema(description = "GitLab username", example = "dutjddnr0916")
        String username,

        @Schema(description = "표시 이름", example = "여성욱")
        String displayName,

        @Schema(description = "아바타 URL. 없으면 null")
        String avatarUrl,

        @Schema(description = """
                GitLab `access_level` 숫자. 10=Guest, 20=Reporter, 30=Developer, 40=Maintainer,
                50=Owner. 라벨은 클라이언트가 매핑한다.
                """, example = "40")
        Integer accessLevel,

        @Schema(description = """
                GitLab이 준 권한 설명. 비어 있으면 null이므로 클라이언트는 `accessLevel`로 대체한다.
                """, example = "Maintainer")
        String accessLevelDescription,

        @Schema(description = """
                이벤트 표본 안의 활동 건수. **0은 "활동이 없다"가 아니라 "이 표본에 없다"는 뜻이다** —
                표본이 최근 100건이라 조용한 멤버는 밀려난다.
                """, example = "20")
        int eventCount,

        @Schema(description = """
                호출자 본인이면 true. **서버가 판정한다** — 클라이언트가 id를 비교하지 않는다.
                GitLab 계정이 연결되지 않은 호출자면 전원 false다.
                """, example = "false")
        boolean viewer
) {
}
