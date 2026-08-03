package com.sixmen.backend.integration.notion.database.dto;

import java.util.List;

/** 부모 검증 결과와 목적별 생성 결과 및 상태별 집계를 함께 반환한다. */
public record NotionDatabaseBootstrapResponse(
        NotionDatabaseOverallStatus overallStatus,
        NotionDatabaseParentPageResponse parentPage,
        List<NotionDatabaseItemResponse> items,
        int createdCount,
        int existingCount,
        int failedCount
) {
    /** 응답 항목의 외부 변경이 집계와 어긋나지 않도록 불변 목록으로 보관한다. */
    public NotionDatabaseBootstrapResponse {
        items = List.copyOf(items);
    }
}
