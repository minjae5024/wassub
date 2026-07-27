package com.sixmen.backend.integration.jira.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * {@code POST https://auth.atlassian.com/oauth/token} 응답.
 *
 * <p>refresh token은 <b>회전식</b>이라 갱신 시마다 새 값이 내려온다. 반드시 덮어써야 한다.
 *
 * <p>이 record는 <b>외부 응답 DTO</b>이므로 우리 API 응답에 절대 노출하지 않는다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JiraTokenResponse(
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("refresh_token") String refreshToken,
        @JsonProperty("expires_in") Long expiresIn,
        @JsonProperty("scope") String scope,
        @JsonProperty("token_type") String tokenType
) {
}
