package com.sixmen.backend.integration.notion.database.domain;

/** Notion Database 생성 작업의 대기, 선점, 사용, 재시도 및 수동 조정 필요 상태를 나타낸다. */
public enum NotionDatabaseMappingStatus {
    PENDING,
    CREATING,
    ACTIVE,
    FAILED,
    RECONCILIATION_REQUIRED
}
