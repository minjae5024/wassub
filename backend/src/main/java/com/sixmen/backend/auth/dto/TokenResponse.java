package com.sixmen.backend.auth.dto;

// ponytail: tokenType(Bearer) 필드 생략 — 고정값. 클라이언트가 안다. expiresIn은 발급 시점 고정(만료초).
public record TokenResponse(
        String accessToken,
        String refreshToken,
        long expiresIn
) {}
