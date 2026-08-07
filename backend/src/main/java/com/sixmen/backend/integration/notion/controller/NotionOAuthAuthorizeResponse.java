package com.sixmen.backend.integration.notion.controller;

import com.sixmen.backend.integration.notion.service.NotionOAuthStartResult;
import java.net.URI;
import java.time.Instant;
import java.util.Objects;

/** 브라우저 이동에 필요한 승인 URL과 OAuth 시도 만료 시각만 외부에 공개한다. */
public record NotionOAuthAuthorizeResponse(
        URI authorizationUrl,
        Instant expiresAt
) {

    /**
     * Service 결과를 API 응답 형태로 변환한다.
     * OAuth 토큰이나 Client Secret을 필드로 추가하지 않아 외부 노출 가능성을 구조적으로 차단한다.
     */
    public static NotionOAuthAuthorizeResponse from(NotionOAuthStartResult result) {
        Objects.requireNonNull(result, "result");
        return new NotionOAuthAuthorizeResponse(result.authorizationUrl(), result.expiresAt());
    }
}
