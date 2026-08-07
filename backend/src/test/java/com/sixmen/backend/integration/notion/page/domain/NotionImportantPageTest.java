package com.sixmen.backend.integration.notion.page.domain;

import static org.assertj.core.api.Assertions.assertThat;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import org.junit.jupiter.api.Test;

class NotionImportantPageTest {

    @Test
    void importantPage_ownsWorkspaceSnapshot() {
        NotionImportantPage page = NotionImportantPage.create(7L, summary("page-1", "Roadmap"));

        assertThat(page.getWorkspaceId()).isEqualTo(7L);
        assertThat(page.getPageId()).isEqualTo("page-1");
        assertThat(page.getTitle()).isEqualTo("Roadmap");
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
