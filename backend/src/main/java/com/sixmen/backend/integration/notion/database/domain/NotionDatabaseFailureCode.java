package com.sixmen.backend.integration.notion.database.domain;

/** 외부 Notion 작업 실패를 저장 가능한 안정된 분류로 축약한다. */
public enum NotionDatabaseFailureCode {
    BAD_REQUEST,
    FORBIDDEN,
    NOT_FOUND,
    CONFLICT,
    RATE_LIMITED,
    PROVIDER_UNAVAILABLE,
    NETWORK_ERROR,
    INVALID_RESPONSE,
    CONNECTION_UNAVAILABLE,
    UNKNOWN_PROVIDER_ERROR,
    CREATE_OUTCOME_UNKNOWN
}
