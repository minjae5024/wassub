package com.sixmen.backend.integration.notion.database.service;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;

/** 짧은 상태 트랜잭션 밖의 orchestration이 이어서 처리할 Database 작업 스냅샷이다. */
public record NotionDatabaseWorkItem(
        Long mappingId,
        NotionDatabasePurpose purpose,
        NotionDatabaseMappingStatus status,
        String parentPageId,
        String databaseId,
        String dataSourceId,
        String url
) {
}
