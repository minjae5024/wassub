package com.sixmen.backend.integration.notion.page.dto;

import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.page.domain.NotionImportantPage;
import com.sixmen.backend.integration.notion.page.domain.NotionPageFavorite;

/** Notion 페이지 정보와 현재 사용자 favorite·Workspace 공용 important 상태를 반환하는 응답 DTO. */
public record NotionPageResponse(
        String pageId,
        String title,
        String url,
        String icon,
        String lastEditedTime,
        boolean favorite,
        boolean important
) {

    public static NotionPageResponse from(NotionPageSummary page, boolean favorite, boolean important) {
        return new NotionPageResponse(
                page.id(), page.title(), page.url(), page.icon(), page.lastEditedTime(),
                favorite, important);
    }

    public static NotionPageResponse from(NotionImportantPage page, boolean favorite) {
        return new NotionPageResponse(
                page.getPageId(), page.getTitle(), page.getUrl(), page.getIcon(), page.getLastEditedTime(),
                favorite, true);
    }

    public static NotionPageResponse from(NotionPageFavorite page, boolean important) {
        return new NotionPageResponse(
                page.getPageId(), page.getTitle(), page.getUrl(), page.getIcon(), page.getLastEditedTime(),
                true, important);
    }
}
