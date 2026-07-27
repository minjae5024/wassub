package com.sixmen.backend.integration.notion.service;

import java.net.URI;
import java.time.Instant;
import java.util.Objects;

/** 브라우저가 이동할 Notion 승인 URL과 OAuth 시도의 만료 시각을 반환한다. */
public record NotionOAuthStartResult(URI authorizationUrl, Instant expiresAt) {

    /** 응답에 필요한 두 값이 누락된 결과 생성을 방지한다. */
    public NotionOAuthStartResult {
        Objects.requireNonNull(authorizationUrl, "authorizationUrl");
        Objects.requireNonNull(expiresAt, "expiresAt");
    }
}
