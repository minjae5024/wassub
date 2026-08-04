package com.sixmen.backend.integration.notion.page.service;

import com.sixmen.backend.integration.notion.client.NotionPageSearchResult;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.page.domain.NotionPageCategory;
import com.sixmen.backend.integration.notion.page.domain.NotionPagePreference;
import com.sixmen.backend.integration.notion.page.dto.NotionPagePreferenceRequest;
import com.sixmen.backend.integration.notion.page.dto.NotionPageMarkdownResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPageResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPageSearchResponse;
import com.sixmen.backend.integration.notion.page.repository.NotionPagePreferenceRepository;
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

/**
 * Workspace가 공동으로 사용하는 페이지 분류를 조회·변경하는 애플리케이션 서비스.
 *
 * <p>MEMBER와 OWNER는 모두 검색·등록 목록을 볼 수 있지만, 공용 상태를 바꾸는 요청은
 * {@link WorkspaceAuthorizationService#requireOwner(Long, Long)}로 OWNER만 통과시킨다. 분류 저장소는
 * 분류와 검증된 페이지 snapshot을 함께 보관하여 등록 목록에서 provider N+1 조회를 만들지 않는다.
 */
@Service
@Transactional(readOnly = true)
public class NotionWorkspacePageService {

    private static final int PROVIDER_PAGE_SIZE = 100;
    private static final int RESULT_LIMIT = 20;
    private static final int LOOKAHEAD_LIMIT = RESULT_LIMIT + 1;

    private final WorkspaceAuthorizationService authorizationService;
    private final NotionApiService notionApiService;
    private final NotionPagePreferenceRepository preferenceRepository;

    /** Workspace 권한 게이트, Notion 페이지 조회 경계, 공용 분류 저장소를 조립한다. */
    public NotionWorkspacePageService(
            WorkspaceAuthorizationService authorizationService,
            NotionApiService notionApiService,
            NotionPagePreferenceRepository preferenceRepository
    ) {
        this.authorizationService = authorizationService;
        this.notionApiService = notionApiService;
        this.preferenceRepository = preferenceRepository;
    }

    /**
     * Notion의 cursor 검색 결과에 해당 팀의 공용 favorite·important 상태를 병합한다.
     *
     * <p>검색 결과에 없는 페이지의 분류는 조회하지 않는다. 검색 결과 단위로만 상태를 한 번에 읽어
     * N+1 DB 조회를 피하고, provider가 전달한 다음 cursor는 변경하지 않고 반환한다.
     */
    public NotionPageSearchResponse search(Long userId, Long workspaceId) {
        authorizationService.requireMember(userId, workspaceId);
        LinkedHashMap<String, NotionPageSummary> collected = collectPages(workspaceId);
        boolean truncated = collected.size() > RESULT_LIMIT;
        List<NotionPageSummary> visiblePages = collected.values().stream().limit(RESULT_LIMIT).toList();
        Map<String, NotionPagePreference> preferences = visiblePages.isEmpty()
                ? Map.of()
                : preferenceRepository.findAllByWorkspaceIdAndPageIdIn(workspaceId,
                                visiblePages.stream().map(NotionPageSummary::id).toList())
                        .stream().collect(Collectors.toMap(NotionPagePreference::getPageId, Function.identity()));
        List<NotionPageResponse> pages = visiblePages.stream()
                .map(page -> NotionPageResponse.from(page, preferences.get(page.id())))
                .toList();
        return new NotionPageSearchResponse(pages, truncated);
    }

    /** provider cursor를 내부 순회해 중복이 없는 일반 Page를 최대 21개까지 모은다. */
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

    /**
     * 지정한 공용 분류에 등록된 페이지를 저장된 canonical snapshot과 함께 반환한다.
     *
     * <p>OWNER가 변경 시점에 Notion 접근 권한과 표시 정보를 검증해 저장하므로 목록 조회는 저장소 한 번으로
     * 끝난다. 삭제되거나 접근 권한이 사라진 페이지의 후속 정리는 별도 동기화 요구사항으로 남긴다.
     */
    public List<NotionPageResponse> listRegistered(
            Long userId, Long workspaceId, NotionPageCategory category) {
        authorizationService.requireMember(userId, workspaceId);
        return preferenceRepository.findAllByWorkspaceId(workspaceId).stream()
                .filter(preference -> hasCategory(preference, category))
                .map(NotionPageResponse::from)
                .toList();
    }

    /** 멤버 권한을 검증한 뒤 Notion이 반환한 Markdown을 변경 없이 전달한다. */
    public NotionPageMarkdownResponse retrieveMarkdown(Long userId, Long workspaceId, String pageId) {
        authorizationService.requireMember(userId, workspaceId);
        return new NotionPageMarkdownResponse(
                notionApiService.retrievePageMarkdown(workspaceId, pageId));
    }

    /**
     * OWNER가 요청한 공용 분류를 변경하고, Notion에서 확인한 페이지 정보로 결과를 돌려준다.
     *
     * <p>임의 pageId를 등록하는 것을 막기 위해 저장보다 먼저 Notion API를 조회한다. 두 상태가 모두
     * false이면 별도 "미분류" 행을 남기지 않고 기존 분류를 삭제한다.
     */
    @Transactional
    public NotionPageResponse updatePreference(
            Long userId, Long workspaceId, String pageId, NotionPagePreferenceRequest request) {
        authorizationService.requireOwner(userId, workspaceId);
        NotionPageSummary page = notionApiService.retrievePage(workspaceId, pageId);
        String canonicalPageId = page.id();
        NotionPagePreference preference = preferenceRepository
                .findByWorkspaceIdAndPageId(workspaceId, canonicalPageId)
                .orElse(null);

        if (!request.favorite() && !request.important()) {
            if (preference != null) {
                preferenceRepository.delete(preference);
            }
            return NotionPageResponse.from(page, null);
        }

        if (preference == null) {
            preference = NotionPagePreference.create(workspaceId, page, request.favorite(), request.important());
        } else {
            preference.changePreference(page, request.favorite(), request.important());
        }
        // ponytail: 변경 결과를 즉시 다른 팀 멤버 검색에 합치려면 새 행과 기존 행 모두 저장 경계를 통과해야 한다.
        preferenceRepository.save(preference);
        return NotionPageResponse.from(page, preference);
    }

    private boolean hasCategory(NotionPagePreference preference, NotionPageCategory category) {
        return switch (category) {
            case ALL -> true;
            case FAVORITE -> preference.isFavorite();
            case IMPORTANT -> preference.isImportant();
        };
    }
}
