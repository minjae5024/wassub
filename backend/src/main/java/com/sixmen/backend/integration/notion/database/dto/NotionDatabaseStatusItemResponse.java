package com.sixmen.backend.integration.notion.database.dto;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseFailureCode;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;

/** 한 고정 목적의 저장 상태와 외부 resource 식별자를 provider 호출 없이 반환한다. */
public record NotionDatabaseStatusItemResponse(
        NotionDatabasePurpose purpose,
        Long databaseMappingId,
        String title,
        String parentPageId,
        String notionDatabaseId,
        String notionDataSourceId,
        String notionUrl,
        NotionDatabaseConfigurationStatus status,
        NotionDatabaseFailureCode failureCode
) {
}
