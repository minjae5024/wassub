package com.sixmen.backend.integration.notion.database.dto;

/** 서버가 Notion에서 다시 조회해 검증한 부모 페이지 표시 정보다. */
public record NotionDatabaseParentPageResponse(
        String notionPageId,
        String title,
        String notionUrl
) {
}
