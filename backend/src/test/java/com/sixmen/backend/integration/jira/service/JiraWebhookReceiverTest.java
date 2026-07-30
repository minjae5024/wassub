package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jira.cache.FakeCacheStore;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraBoardsResponse;
import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.jira.repository.JiraConnectionDetailRepository;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 웹훅 수신 시 캐시 무효화 범위.
 *
 * <p>연동 계정은 팀 프로젝트 밖의 이슈도 볼 수 있어 무관한 이벤트가 들어온다. 그때마다 전체
 * 보드 캐시를 비우면 캐시를 넣은 의미가 없어진다. 반대로 <b>비워야 할 때 건너뛰면 화면이 조용히
 * 낡으므로</b>, 애매하면 비우는 쪽(fail-open)임을 함께 고정한다.
 */
class JiraWebhookReceiverTest {

    private static final String TOKEN = "webhook-token";
    private static final Long OWNER_ID = 1L;

    /** 우리가 추적하는 보드 10(프로젝트 TEAM), 그리고 프로젝트가 없는 보드 20. */
    private static final long TEAM_BOARD = 10L;
    private static final long NO_PROJECT_BOARD = 20L;

    private FakeCacheStore store;
    private SingleFlightCache cache;
    private JiraApiClient apiClient;
    private JiraEventLogService eventLogService;
    private JiraWebhookReceiver receiver;

    @BeforeEach
    void setUp() {
        store = new FakeCacheStore();
        cache = new SingleFlightCache(store, new ObjectMapper());

        JiraConnectionDetailRepository detailRepository = mock(JiraConnectionDetailRepository.class);
        JiraConnectionDetail detail = JiraConnectionDetail.builder()
                .ownerId(OWNER_ID)
                .cloudId("cloud-1")
                .siteUrl("https://example.atlassian.net")
                .build();
        detail.assignWebhookTokenIfAbsent(TOKEN);
        when(detailRepository.findByWebhookToken(TOKEN)).thenReturn(Optional.of(detail));

        apiClient = mock(JiraApiClient.class);
        when(apiClient.boards(anyLong())).thenReturn(boardsResponse());

        eventLogService = mock(JiraEventLogService.class);

        receiver = new JiraWebhookReceiver(
                detailRepository, apiClient, cache, eventLogService, new ObjectMapper());
    }

    private static JiraBoardsResponse boardsResponse() {
        return new JiraBoardsResponse(0, 50, 2, true, List.of(
                new JiraBoardsResponse.Board(TEAM_BOARD, "team board", "scrum",
                        new JiraBoardsResponse.Location("Team", "TEAM")),
                new JiraBoardsResponse.Board(NO_PROJECT_BOARD, "orphan board", "kanban", null)));
    }

    /** 위젯·내 작업 캐시를 미리 채워 둔다. 무효화 여부를 이걸로 판정한다. */
    private void primeWidgetCaches() {
        for (long boardId : List.of(TEAM_BOARD, NO_PROJECT_BOARD)) {
            for (String widget : List.of("sprint", "activity", "due")) {
                cache.getOrLoad("jira:w:" + OWNER_ID + ":" + boardId + ":" + widget,
                        Duration.ofMinutes(5),
                        new TypeReference<String>() {
                        }, () -> "cached");
            }
            prime(JiraMyWorkService.cacheKey(OWNER_ID, boardId));
        }
    }

    private void prime(String key) {
        cache.getOrLoad(key, Duration.ofMinutes(5), new TypeReference<String>() {
        }, () -> "cached");
    }

    private boolean cached(long boardId, String widget) {
        return store.containsKey("jira:w:" + OWNER_ID + ":" + boardId + ":" + widget);
    }

    private boolean myWorkCached(long boardId) {
        return store.containsKey(JiraMyWorkService.cacheKey(OWNER_ID, boardId));
    }

    private static String payload(String projectKey) {
        if (projectKey == null) {
            return "{ \"webhookEvent\": \"jira:issue_updated\" }";
        }
        return """
                {
                  "webhookEvent": "jira:issue_updated",
                  "issue": { "key": "%s-1", "fields": { "summary": "s", "project": { "key": "%s" } } }
                }
                """.formatted(projectKey, projectKey);
    }

    @Test
    @DisplayName("★ 추적하지 않는 프로젝트의 이벤트는 해당 보드 캐시를 건드리지 않는다")
    void ignoresEventFromUntrackedProject() {
        primeWidgetCaches();

        receiver.handle(TOKEN, payload("OTHER"));

        assertThat(cached(TEAM_BOARD, "sprint")).isTrue();
        assertThat(cached(TEAM_BOARD, "activity")).isTrue();
        assertThat(cached(TEAM_BOARD, "due")).isTrue();
    }

    @Test
    @DisplayName("보드의 프로젝트를 모르면 그 보드는 비운다 (fail-open)")
    void evictsBoardWithUnknownProjectRegardlessOfEvent() {
        primeWidgetCaches();

        receiver.handle(TOKEN, payload("OTHER"));

        // 이 보드가 OTHER의 영향을 받는지 판단할 근거가 없다. 낡은 채 남기는 것보다 비우는 편이 낫다.
        assertThat(cached(NO_PROJECT_BOARD, "sprint")).isFalse();
    }

    @Test
    @DisplayName("추적 중인 프로젝트의 이벤트는 해당 보드의 캐시를 비운다")
    void evictsBoardsOfMatchingProject() {
        primeWidgetCaches();
        cache.getOrLoad("jira:w:2:" + TEAM_BOARD + ":sprint", Duration.ofMinutes(5),
                new TypeReference<String>() {
                }, () -> "other-owner-cached");

        receiver.handle(TOKEN, payload("TEAM"));

        assertThat(cached(TEAM_BOARD, "sprint")).isFalse();
        assertThat(cached(TEAM_BOARD, "activity")).isFalse();
        assertThat(cached(TEAM_BOARD, "due")).isFalse();
        assertThat(store.containsKey("jira:w:2:" + TEAM_BOARD + ":sprint")).isTrue();
    }

    @Test
    @DisplayName("★ 이벤트의 프로젝트를 알 수 없으면 전부 비운다 (fail-open — 조용히 낡는 것이 더 나쁘다)")
    void evictsEverythingWhenProjectUnknown() {
        primeWidgetCaches();

        receiver.handle(TOKEN, payload(null));

        assertThat(cached(TEAM_BOARD, "sprint")).isFalse();
        assertThat(cached(NO_PROJECT_BOARD, "sprint")).isFalse();
    }

    @Test
    @DisplayName("페이로드가 깨져 있어도 캐시는 비운다 (파싱 실패 = 알 수 없음)")
    void evictsWhenPayloadIsBroken() {
        primeWidgetCaches();

        receiver.handle(TOKEN, "not-json");

        assertThat(cached(TEAM_BOARD, "sprint")).isFalse();
    }

    @Test
    @DisplayName("이벤트 로그 적재가 실패해도 캐시 무효화는 계속한다")
    void evictsEvenWhenEventLogFails() {
        primeWidgetCaches();
        doThrow(new IllegalStateException("db down")).when(eventLogService).record(anyLong(), any());

        receiver.handle(TOKEN, payload("TEAM"));

        assertThat(cached(TEAM_BOARD, "sprint")).isFalse();
    }

    @Test
    @DisplayName("보드 목록 조회는 이벤트마다 하지 않고 캐시를 재사용한다")
    void reusesBoardListAcrossEvents() {
        receiver.handle(TOKEN, payload("TEAM"));
        receiver.handle(TOKEN, payload("TEAM"));
        receiver.handle(TOKEN, payload("TEAM"));

        org.mockito.Mockito.verify(apiClient, org.mockito.Mockito.times(1)).boards(OWNER_ID);
    }

    @Test
    @DisplayName("★ 웹훅 이벤트는 토큰 소유자의 ID와 함께 저장된다")
    void recordsEventForWebhookOwner() {
        receiver.handle(TOKEN, payload("TEAM"));

        org.mockito.Mockito.verify(eventLogService).record(
                org.mockito.Mockito.eq(OWNER_ID), any());
    }

    @Test
    @DisplayName("★ 내 작업 칸반 캐시도 해당 보드 것만 비운다")
    void evictsMyWorkOfMatchingBoard() {
        primeWidgetCaches();

        receiver.handle(TOKEN, payload("TEAM"));

        assertThat(myWorkCached(TEAM_BOARD)).isFalse();
    }

    @Test
    @DisplayName("무관한 프로젝트의 이벤트는 내 작업 캐시를 건드리지 않는다")
    void keepsMyWorkOfUntrackedProject() {
        primeWidgetCaches();

        receiver.handle(TOKEN, payload("OTHER"));

        assertThat(myWorkCached(TEAM_BOARD)).isTrue();
    }

    @Test
    @DisplayName("★ 이슈 상세는 이벤트가 가리키는 이슈 한 건만 비운다")
    void evictsOnlyTheAffectedIssueDetail() {
        prime(JiraIssueDetailService.cacheKey(OWNER_ID, "TEAM-1"));
        prime(JiraIssueDetailService.cacheKey(OWNER_ID, "TEAM-2"));

        receiver.handle(TOKEN, payload("TEAM"));

        assertThat(store.containsKey(JiraIssueDetailService.cacheKey(OWNER_ID, "TEAM-1"))).isFalse();
        // 다른 이슈의 상세는 남는다. 이슈 키로 정확히 짚으므로 과잉 무효화가 없다.
        assertThat(store.containsKey(JiraIssueDetailService.cacheKey(OWNER_ID, "TEAM-2"))).isTrue();
    }

    @Test
    @DisplayName("★ 추적 보드 밖 프로젝트의 이벤트라도 그 이슈 상세는 비운다")
    void evictsIssueDetailEvenWhenProjectIsUntracked() {
        prime(JiraIssueDetailService.cacheKey(OWNER_ID, "OTHER-1"));

        receiver.handle(TOKEN, payload("OTHER"));

        // 볼 수 있는 이슈면 추적 보드와 무관하게 상세를 열어 뒀을 수 있다.
        assertThat(store.containsKey(JiraIssueDetailService.cacheKey(OWNER_ID, "OTHER-1"))).isFalse();
    }

    @Test
    @DisplayName("이슈 상세 캐시는 소유자별로 분리된다")
    void doesNotEvictAnotherOwnersIssueDetail() {
        prime(JiraIssueDetailService.cacheKey(2L, "TEAM-1"));

        receiver.handle(TOKEN, payload("TEAM"));

        assertThat(store.containsKey(JiraIssueDetailService.cacheKey(2L, "TEAM-1"))).isTrue();
    }
}
