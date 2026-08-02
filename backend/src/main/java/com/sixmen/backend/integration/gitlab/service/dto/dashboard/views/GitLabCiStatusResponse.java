package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "커밋에 기록된 외부 CI 상태 하나. Jenkins가 GitLab Commit Status API로 올린 값이다")
public record GitLabCiStatusResponse(

        @Schema(description = "Jenkins가 올린 잡 이름", example = "jenkins-build")
        String name,

        @Schema(description = """
                GitLab commit status 원본값(`success`, `failed`, `running`, `pending`, `canceled` 등).
                대표 상태 판정은 서버가 하지 않는다.
                """, example = "success")
        String status,

        @Schema(description = "Jenkins 빌드 페이지 링크. 조립하지 말고 이 값을 그대로 쓴다")
        String targetUrl,

        @Schema(description = "Jenkins가 넣은 설명", example = "success")
        String description,

        @Schema(description = """
                빌드 완료 시각. 진행 중이면 null이다 — 실측(2026-07-31) Jenkins는 완료 시점만 올린다.
                """)
        Instant finishedAt,

        @Schema(description = """
                실패해도 무시 가능한 잡인지. 실패 판정에 반영할지는 표시 정책이라 서버가 걸르지 않는다.
                """, example = "false")
        boolean allowFailure
) {
}
