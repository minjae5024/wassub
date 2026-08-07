package com.sixmen.backend.integration.notion.service;

import java.net.URI;
import java.util.Objects;

/** callback 처리 후 브라우저에 전달할 검증 완료 redirect URI를 보관한다. */
public record NotionOAuthCallbackResult(URI redirectUri) {

    public NotionOAuthCallbackResult {
        Objects.requireNonNull(redirectUri, "redirectUri는 필수입니다.");
    }
}
