package com.sixmen.backend.integration.notion.domain;

/** 현재 연결을 후속 Notion API 호출에 사용할 수 있는지 나타낸다. */
public enum NotionConnectionStatus {
    ACTIVE,
    REAUTH_REQUIRED,
    DISCONNECTING,
    REVOKED_PENDING_DELETE
}
