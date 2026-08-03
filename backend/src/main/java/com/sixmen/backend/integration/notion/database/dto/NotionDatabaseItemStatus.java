package com.sixmen.backend.integration.notion.database.dto;

/** 이번 요청에서 각 목적별 Database가 처리된 결과다. */
public enum NotionDatabaseItemStatus {
    CREATED,
    EXISTING,
    FAILED
}
