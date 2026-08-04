package com.sixmen.backend.integration.notion.page.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.inOrder;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.notion.client.NotionPageSearchResult;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.page.domain.NotionPagePreference;
import com.sixmen.backend.integration.notion.page.domain.NotionPageCategory;
import com.sixmen.backend.integration.notion.page.dto.NotionPagePreferenceRequest;
import com.sixmen.backend.integration.notion.page.dto.NotionPageResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPageSearchResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPageMarkdownResponse;
import com.sixmen.backend.integration.notion.page.repository.NotionPagePreferenceRepository;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class NotionWorkspacePageServiceTest {

    private static final Long WORKSPACE_ID = 1L;
    private static final Long MEMBER_ID = 10L;
    private static final Long OWNER_ID = 20L;
    private static final String PAGE_ID = "page-1";
    private static final String REQUESTED_PAGE_ID = "requested-page-id";
    private static final String CANONICAL_PAGE_ID = "canonical-page-id";

    @Mock private WorkspaceAuthorizationService authorizationService;
    @Mock private NotionApiService notionApiService;
    @Mock private NotionPagePreferenceRepository preferenceRepository;
    @InjectMocks private NotionWorkspacePageService service;

    /** 멤버 권한 검사가 Provider 조회보다 먼저 실행되고 Markdown 원문은 그대로 응답 DTO에 담긴다. */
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
    void search_memberSearch_mergesWorkspaceSharedFavoriteAndImportant() {
        when(notionApiService.searchPages(WORKSPACE_ID, null, 100)).thenReturn(
                new NotionPageSearchResult(List.of(page("roadmap")), null));
        when(preferenceRepository.findAllByWorkspaceIdAndPageIdIn(WORKSPACE_ID, List.of(PAGE_ID)))
                .thenReturn(List.of(NotionPagePreference.create(WORKSPACE_ID, page("roadmap"), true, true)));

        NotionPageSearchResponse response = service.search(MEMBER_ID, WORKSPACE_ID);

        assertThat(response.truncated()).isFalse();
        assertThat(response.pages()).containsExactly(new NotionPageResponse(
                PAGE_ID, "roadmap", "https://www.notion.so/page-1", "🗺️", "2026-07-28T00:00:00.000Z", true, true));
        verify(authorizationService).requireMember(MEMBER_ID, WORKSPACE_ID);
    }

    @Test
    void search_collectsNextCursorAndTruncatesAtTwentyVisiblePages() {
        when(notionApiService.searchPages(WORKSPACE_ID, null, 100)).thenReturn(
                new NotionPageSearchResult(pages(1, 12), "cursor-2"));
        when(notionApiService.searchPages(WORKSPACE_ID, "cursor-2", 100)).thenReturn(
                new NotionPageSearchResult(pages(13, 21), null));

        NotionPageSearchResponse response = service.search(MEMBER_ID, WORKSPACE_ID);

        assertThat(response.pages()).hasSize(20);
        assertThat(response.pages()).extracting(NotionPageResponse::pageId)
                .containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(1, 20)
                        .mapToObj(index -> "page-" + index)
                        .toList());
        assertThat(response.truncated()).isTrue();
    }

    @Test
    void search_deduplicatesPagesBeforeCalculatingTruncated() {
        List<NotionPageSummary> secondPage = new java.util.ArrayList<>();
        secondPage.add(page("page-15", "Page 15"));
        secondPage.addAll(pages(16, 20));
        when(notionApiService.searchPages(WORKSPACE_ID, null, 100)).thenReturn(
                new NotionPageSearchResult(pages(1, 15), "cursor-2"));
        when(notionApiService.searchPages(WORKSPACE_ID, "cursor-2", 100)).thenReturn(
                new NotionPageSearchResult(secondPage, null));

        NotionPageSearchResponse response = service.search(MEMBER_ID, WORKSPACE_ID);

        assertThat(response.pages()).hasSize(20);
        assertThat(response.truncated()).isFalse();
    }

    @Test
    void updatePreference_memberChange_rejectsBeforeNotionLookup() {
        when(authorizationService.requireOwner(MEMBER_ID, WORKSPACE_ID))
                .thenThrow(new BusinessException(HttpStatus.FORBIDDEN, "팀 OWNER만 관리할 수 있습니다."));

        assertThatThrownBy(() -> service.updatePreference(MEMBER_ID, WORKSPACE_ID, PAGE_ID,
                new NotionPagePreferenceRequest(true, false)))
                .isInstanceOf(BusinessException.class)
                .extracting("status").isEqualTo(HttpStatus.FORBIDDEN);

        verify(notionApiService, never()).retrievePage(any(), any());
        verify(preferenceRepository, never()).save(any());
    }

    @Test
    void updatePreference_ownerChange_savesOnlyPageRetrievedFromNotion() {
        when(notionApiService.retrievePage(WORKSPACE_ID, REQUESTED_PAGE_ID))
                .thenReturn(page(CANONICAL_PAGE_ID, "official roadmap"));
        when(preferenceRepository.findByWorkspaceIdAndPageId(WORKSPACE_ID, CANONICAL_PAGE_ID))
                .thenReturn(Optional.empty());

        NotionPageResponse response = service.updatePreference(OWNER_ID, WORKSPACE_ID, REQUESTED_PAGE_ID,
                new NotionPagePreferenceRequest(true, false));

        assertThat(response).isEqualTo(new NotionPageResponse(
                CANONICAL_PAGE_ID, "official roadmap", "https://www.notion.so/canonical-page-id", "🗺️",
                "2026-07-28T00:00:00.000Z", true, false));
        verify(authorizationService).requireOwner(OWNER_ID, WORKSPACE_ID);
        verify(preferenceRepository).findByWorkspaceIdAndPageId(WORKSPACE_ID, CANONICAL_PAGE_ID);
        verify(preferenceRepository).save(argThat(preference ->
                CANONICAL_PAGE_ID.equals(preference.getPageId())
                        && "official roadmap".equals(snapshotValue(preference, "getTitle"))
                        && "https://www.notion.so/canonical-page-id".equals(snapshotValue(preference, "getUrl"))
                        && "🗺️".equals(snapshotValue(preference, "getIcon"))
                        && "2026-07-28T00:00:00.000Z".equals(snapshotValue(preference, "getLastEditedTime"))));
    }

    @Test
    void updatePreference_ownerClearsBothStates_deletesExistingPreference() {
        NotionPagePreference preference = NotionPagePreference.create(
                WORKSPACE_ID, page(CANONICAL_PAGE_ID, "official roadmap"), true, true);
        when(notionApiService.retrievePage(WORKSPACE_ID, REQUESTED_PAGE_ID))
                .thenReturn(page(CANONICAL_PAGE_ID, "official roadmap"));
        when(preferenceRepository.findByWorkspaceIdAndPageId(WORKSPACE_ID, CANONICAL_PAGE_ID))
                .thenReturn(Optional.of(preference));

        NotionPageResponse response = service.updatePreference(OWNER_ID, WORKSPACE_ID, REQUESTED_PAGE_ID,
                new NotionPagePreferenceRequest(false, false));

        assertThat(response.favorite()).isFalse();
        assertThat(response.important()).isFalse();
        verify(preferenceRepository).delete(preference);
        verify(preferenceRepository, never()).save(any());
    }

    @Test
    void listRegistered_returnsStoredSnapshotWithoutPerPageNotionLookup() {
        NotionPagePreference preference = storedPage(
                PAGE_ID, "stored roadmap", "https://www.notion.so/stored-page", "📌",
                "2026-07-20T00:00:00.000Z", true, false);
        when(preferenceRepository.findAllByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of(preference));

        List<NotionPageResponse> response =
                service.listRegistered(MEMBER_ID, WORKSPACE_ID, NotionPageCategory.FAVORITE);

        assertThat(response).containsExactly(new NotionPageResponse(
                PAGE_ID, "stored roadmap", "https://www.notion.so/stored-page", "📌",
                "2026-07-20T00:00:00.000Z", true, false));
        verify(authorizationService).requireMember(MEMBER_ID, WORKSPACE_ID);
        verifyNoInteractions(notionApiService);
    }

    @ParameterizedTest
    @MethodSource("registeredCategoryCases")
    void listRegistered_filtersAllFavoriteAndImportant(String categoryName, List<String> expectedPageIds) {
        List<NotionPagePreference> preferences = List.of(
                storedPage("favorite-page", "Favorite", "https://www.notion.so/favorite-page", null,
                        "2026-07-20T00:00:00.000Z", true, false),
                storedPage("important-page", "Important", "https://www.notion.so/important-page", null,
                        "2026-07-21T00:00:00.000Z", false, true),
                storedPage("both-page", "Both", "https://www.notion.so/both-page", null,
                        "2026-07-22T00:00:00.000Z", true, true));
        when(preferenceRepository.findAllByWorkspaceId(WORKSPACE_ID)).thenReturn(preferences);

        List<NotionPageResponse> response = service.listRegistered(
                MEMBER_ID, WORKSPACE_ID, NotionPageCategory.valueOf(categoryName));

        assertThat(response).extracting(NotionWorkspacePageServiceTest::responsePageId)
                .containsExactlyElementsOf(expectedPageIds);
    }

    private static NotionPageSummary page(String title) {
        return page(PAGE_ID, title);
    }

    private static NotionPageSummary page(String pageId, String title) {
        return new NotionPageSummary(
                pageId, title, "https://www.notion.so/" + pageId, "🗺️", "2026-07-28T00:00:00.000Z");
    }

    /** 저장소가 반환한 snapshot을 production getter 이름과 실제 값까지 갖춘 test double로 만든다. */
    private static List<NotionPageSummary> pages(int first, int last) {
        return java.util.stream.IntStream.rangeClosed(first, last)
                .mapToObj(index -> page("page-" + index, "Page " + index))
                .toList();
    }

    private static NotionPagePreference storedPage(
            String pageId, String title, String url, String icon, String lastEditedTime,
            boolean favorite, boolean important) {
        return mock(NotionPagePreference.class, invocation -> switch (invocation.getMethod().getName()) {
            case "getPageId" -> pageId;
            case "getTitle" -> title;
            case "getUrl" -> url;
            case "getIcon" -> icon;
            case "getLastEditedTime" -> lastEditedTime;
            case "isFavorite" -> favorite;
            case "isImportant" -> important;
            default -> null;
        });
    }

    /** 저장 경계에 전달된 entity가 canonical Notion snapshot을 실제로 보유하는지 getter로 읽는다. */
    private static Object snapshotValue(NotionPagePreference preference, String getterName) {
        try {
            return preference.getClass().getMethod(getterName).invoke(preference);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(getterName + " snapshot getter가 필요합니다.", exception);
        }
    }

    /** 공개 응답 계약이 id가 아닌 pageId accessor를 제공하는지 실제 DTO에서 읽는다. */
    private static String responsePageId(NotionPageResponse response) {
        try {
            return (String) response.getClass().getMethod("pageId").invoke(response);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("NotionPageResponse.pageId() 공개 계약이 필요합니다.", exception);
        }
    }

    private static Stream<Arguments> registeredCategoryCases() {
        return Stream.of(
                Arguments.of("ALL", List.of("favorite-page", "important-page", "both-page")),
                Arguments.of("FAVORITE", List.of("favorite-page", "both-page")),
                Arguments.of("IMPORTANT", List.of("important-page", "both-page"))
        );
    }

}
