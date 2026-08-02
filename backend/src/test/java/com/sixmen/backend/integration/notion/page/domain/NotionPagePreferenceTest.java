package com.sixmen.backend.integration.notion.page.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import org.junit.jupiter.api.Test;

class NotionPagePreferenceTest {

    @Test
    void workspace가_선택한_페이지_분류를_소유한다() {
        NotionPagePreference preference = NotionPagePreference.create(
                10L,
                new NotionPageSummary(
                        "page-1", "Team Space", "https://www.notion.so/page-1", null,
                        "2026-07-28T00:00:00.000Z"),
                true,
                false);

        assertThat(preference.getWorkspaceId()).isEqualTo(10L);
    }
}
