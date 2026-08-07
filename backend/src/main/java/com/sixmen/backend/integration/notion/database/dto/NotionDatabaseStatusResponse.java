package com.sixmen.backend.integration.notion.database.dto;

import java.util.List;

/** 네 고정 목적의 저장 상태와 전체 준비 완료 여부를 반환한다. */
public record NotionDatabaseStatusResponse(
        NotionDatabaseOverallStatus overallStatus,
        List<NotionDatabaseStatusItemResponse> items
) {
    public NotionDatabaseStatusResponse {
        items = List.copyOf(items);
    }
}
