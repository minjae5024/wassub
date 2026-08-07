package com.sixmen.backend.integration.notion.database.dto;

/** 저장된 Database 준비 상태와 아직 행이 없는 응답 전용 상태를 함께 표현한다. */
public enum NotionDatabaseConfigurationStatus {
    NOT_CONFIGURED,
    PENDING,
    CREATING,
    ACTIVE,
    FAILED,
    RECONCILIATION_REQUIRED
}
