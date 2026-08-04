package com.sixmen.backend.integration.notion.page.dto;

/** Notion이 렌더링한 Markdown 원문만 공개하는 응답이다. */
public record NotionPageMarkdownResponse(String markdown) {
}
