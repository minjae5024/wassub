package com.sixmen.backend.integration.notion.page.domain;

import static org.assertj.core.api.Assertions.assertThat;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import org.junit.jupiter.api.Test;

class NotionPageFavoriteTest {

    @Test
    void favorite_ownsUserScopedSnapshot() {
        NotionPageFavorite favorite = NotionPageFavorite.create(7L, 21L, summary("page-1", "Roadmap"));

        assertThat(favorite.getWorkspaceId()).isEqualTo(7L);
        assertThat(favorite.getUserId()).isEqualTo(21L);
        assertThat(favorite.getPageId()).isEqualTo("page-1");
    }

    private NotionPageSummary summary(String pageId, String title) {
        return new NotionPageSummary(
                pageId,
                title,
                "https://www.notion.so/" + pageId,
                null,
                "2026-08-05T00:00:00.000Z");
    }
}
