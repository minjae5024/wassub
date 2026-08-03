package com.sixmen.backend.integration.notion.database.dto;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseFailureCode;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;

/** 한 목적의 저장 식별자와 이번 bootstrap 처리 결과를 외부에 안전하게 노출한다. */
public record NotionDatabaseItemResponse(
        NotionDatabasePurpose purpose,
        Long databaseMappingId,
        String title,
        String notionDatabaseId,
        String notionDataSourceId,
        String notionUrl,
        NotionDatabaseItemStatus status,
        NotionDatabaseFailureCode failureCode
) {
}
