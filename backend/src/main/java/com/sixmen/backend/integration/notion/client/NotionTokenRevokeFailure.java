package com.sixmen.backend.integration.notion.client;

/** 연결 해제 순서와 재시도 정책이 provider 원문 없이 판단할 수 있는 실패 분류다. */
public enum NotionTokenRevokeFailure {
    TOKEN_REJECTED,
    CLIENT_AUTHENTICATION_FAILED,
    RATE_LIMITED,
    PROVIDER_UNAVAILABLE,
    NETWORK_ERROR,
    INVALID_RESPONSE,
    UNKNOWN_PROVIDER_ERROR
}
