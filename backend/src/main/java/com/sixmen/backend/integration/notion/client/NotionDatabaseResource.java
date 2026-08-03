package com.sixmen.backend.integration.notion.client;

import java.util.List;

/** 생성·조회 뒤 상위 서비스가 재사용할 Notion Database 식별 정보다. */
public record NotionDatabaseResource(String id, String url, List<String> dataSourceIds) {
}
