package com.sixmen.backend.integration.notion.client;

/** Notion resource API 호출 실패를 상위 계층의 처리 정책용으로 분류한다. */
public enum NotionApiFailure {
    BAD_REQUEST,
    UNAUTHORIZED,
    FORBIDDEN,
    NOT_FOUND,
    CONFLICT,
    RATE_LIMITED,
    PROVIDER_UNAVAILABLE,
    NETWORK_ERROR,
    INVALID_RESPONSE,
    UNKNOWN_PROVIDER_ERROR
}
