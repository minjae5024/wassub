package com.sixmen.backend.integration.jenkins.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;

/**
 * 수동 빌드 요청.
 *
 * <p>job fullName을 경로 변수가 아니라 본문으로 받는다 — 폴더 안의 job은 이름에 {@code /}가
 * 들어가 경로 변수로 쓸 수 없다.
 *
 * @param jobName    빌드할 job fullName. 목록 조회가 주는 {@code name}을 그대로 쓴다
 * @param parameters 파라미터 이름 → 값. 파라미터 없는 job이면 비우거나 생략한다
 */
public record JenkinsBuildRequest(
        @NotBlank(message = "job 이름은 필수입니다.")
        @Schema(description = "빌드할 job fullName", example = "team/be-ci")
        String jobName,

        @Schema(description = "파라미터 이름 → 값", example = "{\"BRANCH\":\"develop\"}")
        Map<String, String> parameters
) {

    @JsonIgnore
    public Map<String, String> parametersOrEmpty() {
        return parameters == null ? Map.of() : parameters;
    }
}
