package com.sixmen.backend.integration.jenkins.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import org.hibernate.validator.constraints.URL;

/**
 * Jenkins 연동 등록 요청.
 *
 * @param jenkinsUrl Jenkins base URL (예: {@code https://jenkins-1.ssafy.com})
 * @param username   Jenkins 사용자 username (Admin 권한 필요)
 * @param apiKey     Jenkins API Key
 */
public record JenkinsConnectRequest(
        @Schema(description = "Jenkins base URL", example = "https://jenkins.example.com")
        @NotBlank(message = "Jenkins URL은 필수입니다.")
        @URL(message = "올바른 URL 형식이 아닙니다.")
        String jenkinsUrl,

        @Schema(description = "Jenkins Admin Username", example = "admin")
        @NotBlank(message = "Jenkins username은 필수입니다.")
        String username,

        // Why: example에 실제 토큰을 넣지 않는다. /v3/api-docs 와 /swagger-ui 는 인증 없이 열려 있어
        // 서버에 접근 가능한 누구나 이 값을 읽는다.
        @Schema(description = "Jenkins API Key (Admin 권한). 계정 비밀번호가 아니라 API 토큰이어야 한다.",
                example = "<jenkins-api-token>")
        @NotBlank(message = "Jenkins API Key는 필수입니다.")
        String apiKey
) {}

