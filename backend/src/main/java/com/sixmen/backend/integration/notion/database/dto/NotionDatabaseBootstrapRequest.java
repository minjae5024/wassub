package com.sixmen.backend.integration.notion.database.dto;

import jakarta.validation.constraints.NotBlank;

/** OWNER가 기본 Database의 부모로 선택한 기존 Notion 페이지 식별자다. */
public record NotionDatabaseBootstrapRequest(@NotBlank String parentPageId) {
}
