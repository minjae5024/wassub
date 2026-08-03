package com.sixmen.backend.integration.notion.client;

/** Notion Page 생성 후 서비스가 저장·응답에 사용하는 최소 식별 정보다. */
public record NotionCreatedPage(String id, String url) {
}
