package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 저장소·설정점검 화면 한 장. 세 블록을 함께 담는 이유는 설정 점검이 프로젝트와 브랜치 정보를
 * 판정 근거로 쓰기 때문이다 — 나누면 같은 데이터를 두 번 부른다.
 *
 * <p>이 블록들은 거의 변하지 않으므로 클라이언트가 새로고침에서 제외해도 된다.
 */
@Schema(description = "저장소 상태와 설정 점검")
public record GitLabRepositoryViewResponse(

        @Schema(description = "프로젝트 기본 정보")
        GitLabRepositoryProjectResponse project,

        @Schema(description = "브랜치·언어 집계")
        GitLabRepositoryStatsResponse repository,

        @Schema(description = """
                설정 점검 결과. **권한이 부족하거나 GitLab 조회가 실패하면 이 블록 전체가 null**이다 —
                화면 전체를 막지 않는다. null이면 클라이언트는 이 섹션만 "확인 불가"로 표시한다.

                항목은 enum 선언 순서로 **정렬 완료**이며 0개일 수는 없다.
                """)
        List<GitLabSettingsCheckResponse> settingsHealth
) {
}
