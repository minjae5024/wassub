package com.sixmen.backend.integration.notion.client;

/** provider 원문을 노출하지 않고 갱신 후속 정책을 선택하기 위한 실패 분류다. */
public enum NotionTokenRefreshFailure {
    REAUTHENTICATION_REQUIRED,
    RATE_LIMITED,
    PROVIDER_UNAVAILABLE,
    NETWORK_ERROR,
    INVALID_RESPONSE,
    UNKNOWN_PROVIDER_ERROR
}
