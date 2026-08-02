package com.sixmen.backend.integration.notion.page.dto;

import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.page.domain.NotionPagePreference;

/** Notion 원본 페이지 정보와 팀 공용 분류 상태를 함께 반환하는 응답 DTO. */
public record NotionPageResponse(
        String pageId,
        String title,
        String url,
        String icon,
        String lastEditedTime,
        boolean favorite,
        boolean important
) {

    /** Notion 원본 요약과 저장된 공용 분류를 API 표시 형태로 조합한다. */
    public static NotionPageResponse from(NotionPageSummary page, NotionPagePreference preference) {
        return new NotionPageResponse(
                page.id(), page.title(), page.url(), page.icon(), page.lastEditedTime(),
                preference != null && preference.isFavorite(), preference != null && preference.isImportant());
    }

    /** 저장된 canonical snapshot과 공용 분류를 provider 재조회 없이 공개 응답으로 변환한다. */
    public static NotionPageResponse from(NotionPagePreference preference) {
        return new NotionPageResponse(
                preference.getPageId(), preference.getTitle(), preference.getUrl(), preference.getIcon(),
                preference.getLastEditedTime(), preference.isFavorite(), preference.isImportant());
    }
}
