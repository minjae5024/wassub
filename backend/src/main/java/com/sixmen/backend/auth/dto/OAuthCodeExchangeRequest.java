package com.sixmen.backend.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "OAuth 로그인 일회용 코드 교환 요청")
public record OAuthCodeExchangeRequest(
        @Schema(description = "GitLab 로그인 콜백에서 발급된 60초 일회용 코드") @NotBlank String code
) {}
