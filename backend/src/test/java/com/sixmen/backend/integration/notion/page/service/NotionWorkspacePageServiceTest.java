package com.sixmen.backend.integration.notion.page.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.client.NotionPageSearchResult;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.page.domain.NotionImportantPage;
import com.sixmen.backend.integration.notion.page.domain.NotionPageCategory;
import com.sixmen.backend.integration.notion.page.domain.NotionPageFavorite;
import com.sixmen.backend.integration.notion.page.dto.NotionPageMarkdownResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPagePreferenceRequest;
import com.sixmen.backend.integration.notion.page.dto.NotionPageResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPageSearchResponse;
import com.sixmen.backend.integration.notion.page.repository.NotionImportantPageRepository;
import com.sixmen.backend.integration.notion.page.repository.NotionPageFavoriteRepository;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotionWorkspacePageServiceTest {

    private static final Long WORKSPACE_ID = 1L;
    private static final Long MEMBER_ID = 10L;
    private static final String PAGE_ID = "page-1";

    @Mock private WorkspaceAuthorizationService authorizationService;
    @Mock private NotionApiService notionApiService;
    @Mock private NotionImportantPageRepository importantRepository;
    @Mock private NotionPageFavoriteRepository favoriteRepository;
    @InjectMocks private NotionWorkspacePageService service;

    @Test
    void retrieveMarkdown_memberAuthorizationPrecedesProviderLookupAndPreservesMarkdown() {
        String markdown = "\n# Raw\n  ";
        when(notionApiService.retrievePageMarkdown(WORKSPACE_ID, PAGE_ID)).thenReturn(markdown);

        NotionPageMarkdownResponse response = service.retrieveMarkdown(MEMBER_ID, WORKSPACE_ID, PAGE_ID);

        assertThat(response).isEqualTo(new NotionPageMarkdownResponse(markdown));
        InOrder order = inOrder(authorizationService, notionApiService);
        order.verify(authorizationService).requireMember(MEMBER_ID, WORKSPACE_ID);
        order.verify(notionApiService).retrievePageMarkdown(WORKSPACE_ID, PAGE_ID);
    }

    @Test
    void search_mergesCurrentUserFavoriteAndWorkspaceImportant() {
        NotionPageSummary providerPage = page(PAGE_ID, "Roadmap");
        when(notionApiService.searchPages(WORKSPACE_ID, null, 100))
                .thenReturn(new NotionPageSearchResult(List.of(providerPage), null));
        when(favoriteRepository.findAllByWorkspaceIdAndUserIdAndPageIdIn(
                WORKSPACE_ID, MEMBER_ID, List.of(PAGE_ID)))
                .thenReturn(List.of(NotionPageFavorite.create(WORKSPACE_ID, MEMBER_ID, providerPage)));
        when(importantRepository.findAllByWorkspaceIdAndPageIdIn(WORKSPACE_ID, List.of(PAGE_ID)))
                .thenReturn(List.of(NotionImportantPage.create(WORKSPACE_ID, providerPage)));

        NotionPageSearchResponse response = service.search(MEMBER_ID, WORKSPACE_ID);

        assertThat(response.pages()).containsExactly(new NotionPageResponse(
                PAGE_ID, "Roadmap", "https://www.notion.so/page-1", "🗺️",
                "2026-08-05T00:00:00.000Z", true, true));
    }

    @Test
    void search_collectsNextCursorAndTruncatesAtTwentyVisiblePages() {
        when(notionApiService.searchPages(WORKSPACE_ID, null, 100)).thenReturn(
                new NotionPageSearchResult(pages(1, 12), "cursor-2"));
        when(notionApiService.searchPages(WORKSPACE_ID, "cursor-2", 100)).thenReturn(
                new NotionPageSearchResult(pages(13, 21), null));

        NotionPageSearchResponse response = service.search(MEMBER_ID, WORKSPACE_ID);

        assertThat(response.pages()).hasSize(20);
        assertThat(response.truncated()).isTrue();
    }

    @Test
    void favoriteUpdate_memberStoresOnlyPrincipalFavorite() {
        NotionPageSummary providerPage = page(PAGE_ID, "Roadmap");
        when(notionApiService.retrievePage(WORKSPACE_ID, PAGE_ID)).thenReturn(providerPage);
        when(favoriteRepository.findByWorkspaceIdAndUserIdAndPageId(WORKSPACE_ID, MEMBER_ID, PAGE_ID))
                .thenReturn(Optional.of(NotionPageFavorite.create(WORKSPACE_ID, MEMBER_ID, providerPage)));
        when(importantRepository.findByWorkspaceIdAndPageId(WORKSPACE_ID, PAGE_ID))
                .thenReturn(Optional.empty());

        NotionPageResponse response = service.updatePreference(
                MEMBER_ID, WORKSPACE_ID, PAGE_ID, new NotionPagePreferenceRequest(true, null));

        assertThat(response.favorite()).isTrue();
        verify(authorizationService).requireMember(MEMBER_ID, WORKSPACE_ID);
        verify(authorizationService, never()).requireOwner(any(), any());
        verify(favoriteRepository).upsertSnapshot(
                WORKSPACE_ID, MEMBER_ID, PAGE_ID, "Roadmap", "https://www.notion.so/page-1", "🗺️",
                "2026-08-05T00:00:00.000Z");
        verify(importantRepository, never()).save(any());
    }

    @Test
    void favoriteRemoval_deletesOnlyPrincipalFavorite() {
        NotionPageSummary providerPage = page(PAGE_ID, "Roadmap");
        when(notionApiService.retrievePage(WORKSPACE_ID, PAGE_ID)).thenReturn(providerPage);
        when(favoriteRepository.findByWorkspaceIdAndUserIdAndPageId(WORKSPACE_ID, MEMBER_ID, PAGE_ID))
                .thenReturn(Optional.empty());
        when(importantRepository.findByWorkspaceIdAndPageId(WORKSPACE_ID, PAGE_ID))
                .thenReturn(Optional.empty());

        service.updatePreference(
                MEMBER_ID, WORKSPACE_ID, PAGE_ID, new NotionPagePreferenceRequest(false, null));

        verify(favoriteRepository).deleteByWorkspaceIdAndUserIdAndPageId(WORKSPACE_ID, MEMBER_ID, PAGE_ID);
        verify(importantRepository, never()).deleteByWorkspaceIdAndPageId(any(), any());
    }

    @Test
    void importantUpdate_memberStoresWorkspaceSharedPage() {
        NotionPageSummary providerPage = page(PAGE_ID, "Roadmap");
        when(notionApiService.retrievePage(WORKSPACE_ID, PAGE_ID)).thenReturn(providerPage);
        when(importantRepository.findByWorkspaceIdAndPageId(WORKSPACE_ID, PAGE_ID))
                .thenReturn(Optional.of(NotionImportantPage.create(WORKSPACE_ID, providerPage)));
        when(favoriteRepository.findByWorkspaceIdAndUserIdAndPageId(WORKSPACE_ID, MEMBER_ID, PAGE_ID))
                .thenReturn(Optional.empty());

        NotionPageResponse response = service.updatePreference(
                MEMBER_ID, WORKSPACE_ID, PAGE_ID, new NotionPagePreferenceRequest(null, true));

        assertThat(response.important()).isTrue();
        verify(importantRepository).upsertSnapshot(
                WORKSPACE_ID, PAGE_ID, "Roadmap", "https://www.notion.so/page-1", "🗺️",
                "2026-08-05T00:00:00.000Z");
        verify(favoriteRepository, never()).save(any());
    }

    @Test
    void listRegistered_favoriteUsesCurrentUserAndKeepsResponseFields() {
        NotionPageFavorite favorite = NotionPageFavorite.create(
                WORKSPACE_ID, MEMBER_ID, page(PAGE_ID, "Stored Roadmap"));
        when(favoriteRepository.findAllByWorkspaceIdAndUserId(WORKSPACE_ID, MEMBER_ID))
                .thenReturn(List.of(favorite));

        List<NotionPageResponse> response =
                service.listRegistered(MEMBER_ID, WORKSPACE_ID, NotionPageCategory.FAVORITE);

        assertThat(response).containsExactly(new NotionPageResponse(
                PAGE_ID, "Stored Roadmap", "https://www.notion.so/page-1", "🗺️",
                "2026-08-05T00:00:00.000Z", true, false));
        verifyNoInteractions(notionApiService);
    }

    @Test
    void listRegistered_allMergesSamePageWithBothFlags() {
        NotionPageSummary snapshot = page(PAGE_ID, "Roadmap");
        when(favoriteRepository.findAllByWorkspaceIdAndUserId(WORKSPACE_ID, MEMBER_ID))
                .thenReturn(List.of(NotionPageFavorite.create(WORKSPACE_ID, MEMBER_ID, snapshot)));
        when(importantRepository.findAllByWorkspaceId(WORKSPACE_ID))
                .thenReturn(List.of(NotionImportantPage.create(WORKSPACE_ID, snapshot)));

        List<NotionPageResponse> response =
                service.listRegistered(MEMBER_ID, WORKSPACE_ID, NotionPageCategory.ALL);

        assertThat(response).containsExactly(new NotionPageResponse(
                PAGE_ID, "Roadmap", "https://www.notion.so/page-1", "🗺️",
                "2026-08-05T00:00:00.000Z", true, true));
    }

    private static NotionPageSummary page(String pageId, String title) {
        return new NotionPageSummary(
                pageId, title, "https://www.notion.so/" + pageId, "🗺️", "2026-08-05T00:00:00.000Z");
    }

    private static List<NotionPageSummary> pages(int first, int last) {
        List<NotionPageSummary> pages = new ArrayList<>();
        IntStream.rangeClosed(first, last)
                .mapToObj(index -> page("page-" + index, "Page " + index))
                .forEach(pages::add);
        return pages;
    }
}
