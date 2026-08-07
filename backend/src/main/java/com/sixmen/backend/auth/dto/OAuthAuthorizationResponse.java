package com.sixmen.backend.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "OAuth 인가 페이지로 이동할 주소")
public record OAuthAuthorizationResponse(
        @Schema(description = "브라우저가 이동해야 할 경로", example = "/oauth2/authorization/gitlab")
        String authorizationUrl
) {}
