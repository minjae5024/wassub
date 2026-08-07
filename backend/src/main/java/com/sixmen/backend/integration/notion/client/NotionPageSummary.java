package com.sixmen.backend.integration.notion.client;

/** Notion 페이지를 등록·표시할 때 필요한 provider 원본 표시 정보를 보존하는 불변 요약 모델이다. */
public record NotionPageSummary(String id, String title, String url, String icon, String lastEditedTime) {
}
