package com.sixmen.backend.integration.notion.page.service;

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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Workspace 공용 중요문서와 사용자 개인 즐겨찾기를 조회·변경하는 애플리케이션 서비스. */
@Service
@Transactional(readOnly = true)
public class NotionWorkspacePageService {

    private static final int PROVIDER_PAGE_SIZE = 100;
    private static final int RESULT_LIMIT = 20;
    private static final int LOOKAHEAD_LIMIT = RESULT_LIMIT + 1;

    private final WorkspaceAuthorizationService authorizationService;
    private final NotionApiService notionApiService;
    private final NotionImportantPageRepository importantRepository;
    private final NotionPageFavoriteRepository favoriteRepository;

    public NotionWorkspacePageService(
            WorkspaceAuthorizationService authorizationService,
            NotionApiService notionApiService,
            NotionImportantPageRepository importantRepository,
            NotionPageFavoriteRepository favoriteRepository
    ) {
        this.authorizationService = authorizationService;
        this.notionApiService = notionApiService;
        this.importantRepository = importantRepository;
        this.favoriteRepository = favoriteRepository;
    }

    public NotionPageSearchResponse search(Long userId, Long workspaceId) {
        authorizationService.requireMember(userId, workspaceId);
        LinkedHashMap<String, NotionPageSummary> collected = collectPages(workspaceId);
        boolean truncated = collected.size() > RESULT_LIMIT;
        List<NotionPageSummary> visiblePages = collected.values().stream().limit(RESULT_LIMIT).toList();
        List<String> pageIds = visiblePages.stream().map(NotionPageSummary::id).toList();

        Map<String, NotionImportantPage> importantByPageId = pageIds.isEmpty()
                ? Map.of()
                : importantRepository.findAllByWorkspaceIdAndPageIdIn(workspaceId, pageIds).stream()
                        .collect(Collectors.toMap(NotionImportantPage::getPageId, Function.identity()));
        Map<String, NotionPageFavorite> favoriteByPageId = pageIds.isEmpty()
                ? Map.of()
                : favoriteRepository.findAllByWorkspaceIdAndUserIdAndPageIdIn(workspaceId, userId, pageIds).stream()
                        .collect(Collectors.toMap(NotionPageFavorite::getPageId, Function.identity()));

        List<NotionPageResponse> pages = visiblePages.stream()
                .map(page -> NotionPageResponse.from(
                        page,
                        favoriteByPageId.containsKey(page.id()),
                        importantByPageId.containsKey(page.id())))
                .toList();
        return new NotionPageSearchResponse(pages, truncated);
    }

    private LinkedHashMap<String, NotionPageSummary> collectPages(Long workspaceId) {
        LinkedHashMap<String, NotionPageSummary> pages = new LinkedHashMap<>();
        Set<String> usedCursors = new HashSet<>();
        String cursor = null;
        while (pages.size() < LOOKAHEAD_LIMIT) {
            NotionPageSearchResult searchResult =
                    notionApiService.searchPages(workspaceId, cursor, PROVIDER_PAGE_SIZE);
            for (NotionPageSummary page : searchResult.pages()) {
                pages.putIfAbsent(page.id(), page);
                if (pages.size() == LOOKAHEAD_LIMIT) {
                    break;
                }
            }
            String nextCursor = searchResult.nextCursor();
            if (pages.size() == LOOKAHEAD_LIMIT || nextCursor == null) {
                break;
            }
            if (!usedCursors.add(nextCursor)) {
                throw new IllegalStateException("Notion Search cursor가 반복되었습니다.");
            }
            cursor = nextCursor;
        }
        return pages;
    }

    public List<NotionPageResponse> listRegistered(
            Long userId, Long workspaceId, NotionPageCategory category) {
        authorizationService.requireMember(userId, workspaceId);
        return switch (category) {
            case FAVORITE -> favoriteResponses(userId, workspaceId);
            case IMPORTANT -> importantResponses(userId, workspaceId);
            case ALL -> allResponses(userId, workspaceId);
        };
    }

    private List<NotionPageResponse> favoriteResponses(Long userId, Long workspaceId) {
        List<NotionPageFavorite> favorites =
                favoriteRepository.findAllByWorkspaceIdAndUserId(workspaceId, userId);
        Set<String> importantPageIds = importantIds(workspaceId, pageIds(favorites));
        return favorites.stream()
                .map(favorite -> NotionPageResponse.from(
                        favorite, importantPageIds.contains(favorite.getPageId())))
                .toList();
    }

    private List<NotionPageResponse> importantResponses(Long userId, Long workspaceId) {
        List<NotionImportantPage> importantPages = importantRepository.findAllByWorkspaceId(workspaceId);
        Set<String> favoritePageIds = favoriteIds(workspaceId, userId, importantPages.stream()
                .map(NotionImportantPage::getPageId)
                .toList());
        return importantPages.stream()
                .map(page -> NotionPageResponse.from(page, favoritePageIds.contains(page.getPageId())))
                .toList();
    }

    private List<NotionPageResponse> allResponses(Long userId, Long workspaceId) {
        List<NotionPageFavorite> favorites =
                favoriteRepository.findAllByWorkspaceIdAndUserId(workspaceId, userId);
        List<NotionImportantPage> importantPages = importantRepository.findAllByWorkspaceId(workspaceId);
        Set<String> importantPageIds = importantPages.stream()
                .map(NotionImportantPage::getPageId)
                .collect(Collectors.toSet());

        LinkedHashMap<String, NotionPageResponse> responses = new LinkedHashMap<>();
        favorites.forEach(favorite -> responses.put(
                favorite.getPageId(),
                NotionPageResponse.from(favorite, importantPageIds.contains(favorite.getPageId()))));
        importantPages.forEach(page -> responses.putIfAbsent(
                page.getPageId(),
                NotionPageResponse.from(page, false)));
        return List.copyOf(responses.values());
    }

    private Set<String> importantIds(Long workspaceId, List<String> pageIds) {
        if (pageIds.isEmpty()) {
            return Set.of();
        }
        return importantRepository.findAllByWorkspaceIdAndPageIdIn(workspaceId, pageIds).stream()
                .map(NotionImportantPage::getPageId)
                .collect(Collectors.toSet());
    }

    private Set<String> favoriteIds(Long workspaceId, Long userId, List<String> pageIds) {
        if (pageIds.isEmpty()) {
            return Set.of();
        }
        return favoriteRepository.findAllByWorkspaceIdAndUserIdAndPageIdIn(workspaceId, userId, pageIds).stream()
                .map(NotionPageFavorite::getPageId)
                .collect(Collectors.toSet());
    }

    private List<String> pageIds(List<NotionPageFavorite> favorites) {
        return favorites.stream().map(NotionPageFavorite::getPageId).toList();
    }

    public NotionPageMarkdownResponse retrieveMarkdown(Long userId, Long workspaceId, String pageId) {
        authorizationService.requireMember(userId, workspaceId);
        return new NotionPageMarkdownResponse(notionApiService.retrievePageMarkdown(workspaceId, pageId));
    }

    @Transactional
    public NotionPageResponse updatePreference(
            Long userId, Long workspaceId, String pageId, NotionPagePreferenceRequest request) {
        authorizationService.requireMember(userId, workspaceId);
        NotionPageSummary page = notionApiService.retrievePage(workspaceId, pageId);

        if (request.changesFavorite()) {
            updateFavorite(workspaceId, userId, page, request.favorite());
        } else {
            updateImportant(workspaceId, page, request.important());
        }

        boolean favorite = favoriteRepository
                .findByWorkspaceIdAndUserIdAndPageId(workspaceId, userId, page.id())
                .isPresent();
        boolean important = importantRepository
                .findByWorkspaceIdAndPageId(workspaceId, page.id())
                .isPresent();
        return NotionPageResponse.from(page, favorite, important);
    }

    private void updateFavorite(Long workspaceId, Long userId, NotionPageSummary page, boolean enabled) {
        if (!enabled) {
            favoriteRepository.deleteByWorkspaceIdAndUserIdAndPageId(workspaceId, userId, page.id());
            return;
        }
        favoriteRepository.upsertSnapshot(
                workspaceId, userId, page.id(), page.title(), page.url(), page.icon(), page.lastEditedTime());
    }

    private void updateImportant(Long workspaceId, NotionPageSummary page, boolean enabled) {
        if (!enabled) {
            importantRepository.deleteByWorkspaceIdAndPageId(workspaceId, page.id());
            return;
        }
        importantRepository.upsertSnapshot(
                workspaceId, page.id(), page.title(), page.url(), page.icon(), page.lastEditedTime());
    }
}
