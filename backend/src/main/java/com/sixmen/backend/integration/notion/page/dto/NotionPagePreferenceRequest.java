package com.sixmen.backend.integration.notion.page.dto;

/** OWNER가 팀 공용 페이지 분류를 변경할 때 보내는 상태 값. */
public record NotionPagePreferenceRequest(boolean favorite, boolean important) {
}
