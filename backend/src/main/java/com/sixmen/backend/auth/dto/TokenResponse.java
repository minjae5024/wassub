package com.sixmen.backend.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

// ponytail: tokenType(Bearer) 필드 생략 — 고정값. 클라이언트가 안다. expiresIn은 발급 시점 고정(만료초).
@Schema(description = "토큰 발급 응답")
public record TokenResponse(
        @Schema(description = "액세스 토큰", example = "eyJhbGciOiJIUzI1NiJ9...") String accessToken,
        @Schema(description = "리프레시 토큰", example = "eyJhbGciOiJIUzI1NiJ9...") String refreshToken,
        @Schema(description = "액세스 토큰 만료까지 남은 초수", example = "3600") long expiresIn
) {}
