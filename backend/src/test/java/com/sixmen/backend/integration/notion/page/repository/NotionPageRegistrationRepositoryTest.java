package com.sixmen.backend.integration.notion.page.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.page.domain.NotionImportantPage;
import com.sixmen.backend.integration.notion.page.domain.NotionPageFavorite;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

@DataJpaTest
class NotionPageRegistrationRepositoryTest {

    @Autowired private NotionImportantPageRepository importantRepository;
    @Autowired private NotionPageFavoriteRepository favoriteRepository;

    @Test
    void favoriteUniqueKey_andBatchLookup_areUserScoped() {
        favoriteRepository.saveAndFlush(NotionPageFavorite.create(7L, 21L, summary("page-1")));
        favoriteRepository.saveAndFlush(NotionPageFavorite.create(7L, 22L, summary("page-2")));

        assertThat(favoriteRepository.findAllByWorkspaceIdAndUserId(7L, 21L)).hasSize(1);
        assertThat(favoriteRepository.findAllByWorkspaceIdAndUserId(7L, 22L)).hasSize(1);
        assertThat(favoriteRepository.findAllByWorkspaceIdAndUserIdAndPageIdIn(
                7L, 21L, List.of("page-1", "page-2")))
                .extracting(NotionPageFavorite::getPageId)
                .containsExactly("page-1");

        assertThatThrownBy(() -> favoriteRepository.saveAndFlush(
                NotionPageFavorite.create(7L, 21L, summary("page-1"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sameWorkspace_cannotDuplicateImportantPage() {
        importantRepository.saveAndFlush(NotionImportantPage.create(7L, summary("page-1")));

        assertThatThrownBy(() -> importantRepository.saveAndFlush(
                NotionImportantPage.create(7L, summary("page-1"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private NotionPageSummary summary(String pageId) {
        return new NotionPageSummary(
                pageId,
                "Roadmap",
                "https://www.notion.so/" + pageId,
                null,
                "2026-08-05T00:00:00.000Z");
    }
}
