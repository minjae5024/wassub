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
import com.sixmen.backend.integration.jira.cache.JiraCacheRevalidator;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraBoardsResponse;
import com.sixmen.backend.integration.jira.entity.JiraWorkspaceConnection;
import com.sixmen.backend.integration.jira.repository.JiraWorkspaceConnectionRepository;
import com.sixmen.backend.notification.event.JiraBoardUpdated;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 웹훅 수신 시 캐시 무효화 범위 (팀 단위).
 *
 * <p>토큰 → workspace 연결로 역조회하고, 팀 공유 캐시(팀 위젯·이슈 상세)를 workspace 키로 비운다.
 * my-work는 개인화라 웹훅으로 비우지 않는다. 애매하면 비우는 쪽(fail-open)임을 함께 고정한다.
 */
class JiraWebhookReceiverTest {

    private static final String TOKEN = "webhook-token";
    private static final Long WORKSPACE_ID = 5L;
    private static final Long PRINCIPAL_USER = 1L;

    private static final long TEAM_BOARD = 10L;
    private static final long NO_PROJECT_BOARD = 20L;

    private FakeCacheStore store;
    private SingleFlightCache cache;
    private JiraApiClient apiClient;
    private JiraEventLogService eventLogService;
    private DashboardEventBus eventBus;
    private JiraWebhookReceiver receiver;

    @BeforeEach
    void setUp() {
        store = new FakeCacheStore();
        cache = new SingleFlightCache(store, new ObjectMapper(), new JiraCacheRevalidator());

        JiraWorkspaceConnectionRepository connectionRepository = mock(JiraWorkspaceConnectionRepository.class);
        JiraWorkspaceConnection connection = JiraWorkspaceConnection.create(
                WORKSPACE_ID, "cloud-1", "https://example.atlassian.net",
                "enc:access", "enc:refresh", Instant.now().plus(Duration.ofHours(1)));
        connection.assignWebhookTokenIfAbsent(TOKEN);
        when(connectionRepository.findByWebhookToken(TOKEN)).thenReturn(Optional.of(connection));

        WorkspaceMemberRepository memberRepository = mock(WorkspaceMemberRepository.class);
        WorkspaceMember principal = mock(WorkspaceMember.class);
        when(principal.getUserId()).thenReturn(PRINCIPAL_USER);
        when(memberRepository.findFirstByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(principal));
        when(memberRepository.findAllByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of(principal));

        apiClient = mock(JiraApiClient.class);
        when(apiClient.boards(anyLong())).thenReturn(boardsResponse());

        eventLogService = mock(JiraEventLogService.class);
        eventBus = mock(DashboardEventBus.class);

        receiver = new JiraWebhookReceiver(
                connectionRepository, memberRepository, apiClient, cache, eventLogService, new ObjectMapper(), eventBus);
    }

    private static JiraBoardsResponse boardsResponse() {
        return new JiraBoardsResponse(0, 50, 2, true, List.of(
                new JiraBoardsResponse.Board(TEAM_BOARD, "team board", "scrum",
                        new JiraBoardsResponse.Location("Team", "TEAM")),
                new JiraBoardsResponse.Board(NO_PROJECT_BOARD, "orphan board", "kanban", null)));
    }

    /** 팀 위젯 캐시(workspace 키)와 my-work 캐시(user 키)를 미리 채운다. */
    private void primeWidgetCaches() {
        for (long boardId : List.of(TEAM_BOARD, NO_PROJECT_BOARD)) {
            for (String widget : List.of("sprint", "activity", "due")) {
                cache.getOrLoad("jira:w:" + WORKSPACE_ID + ":" + boardId + ":" + widget,
                        Duration.ofMinutes(5), new TypeReference<String>() {
                        }, () -> "cached");
            }
            prime(JiraMyWorkService.cacheKey(PRINCIPAL_USER, boardId));
        }
    }

    private void prime(String key) {
        cache.getOrLoad(key, Duration.ofMinutes(5), new TypeReference<String>() {
        }, () -> "cached");
    }

    private boolean cached(long boardId, String widget) {
        return store.containsKey("jira:w:" + WORKSPACE_ID + ":" + boardId + ":" + widget);
    }

    private boolean myWorkCached(long boardId) {
        return store.containsKey(JiraMyWorkService.cacheKey(PRINCIPAL_USER, boardId));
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

        assertThat(cached(NO_PROJECT_BOARD, "sprint")).isFalse();
    }

    @Test
    @DisplayName("추적 중인 프로젝트의 이벤트는 해당 보드의 캐시를 비운다")
    void evictsBoardsOfMatchingProject() {
        primeWidgetCaches();
        // 다른 workspace(99)의 캐시는 건드리면 안 된다.
        cache.getOrLoad("jira:w:99:" + TEAM_BOARD + ":sprint", Duration.ofMinutes(5),
                new TypeReference<String>() {
                }, () -> "other-workspace-cached");

        receiver.handle(TOKEN, payload("TEAM"));

        assertThat(cached(TEAM_BOARD, "sprint")).isFalse();
        assertThat(cached(TEAM_BOARD, "activity")).isFalse();
        assertThat(cached(TEAM_BOARD, "due")).isFalse();
        assertThat(store.containsKey("jira:w:99:" + TEAM_BOARD + ":sprint")).isTrue();
    }

    @Test
    @DisplayName("★ 이벤트의 프로젝트를 알 수 없으면 전부 비운다 (fail-open)")
    void evictsEverythingWhenProjectUnknown() {
        primeWidgetCaches();

        receiver.handle(TOKEN, payload(null));

        assertThat(cached(TEAM_BOARD, "sprint")).isFalse();
        assertThat(cached(NO_PROJECT_BOARD, "sprint")).isFalse();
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

        org.mockito.Mockito.verify(apiClient, org.mockito.Mockito.times(1)).boards(PRINCIPAL_USER);
    }

    @Test
    @DisplayName("★ 웹훅 이벤트는 workspace ID와 함께 저장된다")
    void recordsEventForWorkspace() {
        receiver.handle(TOKEN, payload("TEAM"));

        org.mockito.Mockito.verify(eventLogService).record(
                org.mockito.Mockito.eq(WORKSPACE_ID), any());
    }

    @Test
    @DisplayName("★ my-work(칸반)는 워크스페이스 멤버별로 비운다 (SSE 재조회가 최신을 받도록)")
    void evictsMyWorkForMembers() {
        primeWidgetCaches();

        receiver.handle(TOKEN, payload("TEAM"));

        // 멤버(PRINCIPAL_USER)의 my-work 캐시가 stale 백업까지 비워진다.
        assertThat(myWorkCached(TEAM_BOARD)).isFalse();
        assertThat(store.containsKey(JiraMyWorkService.cacheKey(PRINCIPAL_USER, TEAM_BOARD) + ":stale")).isFalse();
    }

    @Test
    @DisplayName("★ 이슈 상세는 이벤트가 가리키는 이슈 한 건만 비운다")
    void evictsOnlyTheAffectedIssueDetail() {
        prime(JiraIssueDetailService.cacheKey(WORKSPACE_ID, "TEAM-1"));
        prime(JiraIssueDetailService.cacheKey(WORKSPACE_ID, "TEAM-2"));

        receiver.handle(TOKEN, payload("TEAM"));

        assertThat(store.containsKey(JiraIssueDetailService.cacheKey(WORKSPACE_ID, "TEAM-1"))).isFalse();
        assertThat(store.containsKey(JiraIssueDetailService.cacheKey(WORKSPACE_ID, "TEAM-2"))).isTrue();
    }

    @Test
    @DisplayName("★ 추적 보드 밖 프로젝트의 이벤트라도 그 이슈 상세는 비운다")
    void evictsIssueDetailEvenWhenProjectIsUntracked() {
        prime(JiraIssueDetailService.cacheKey(WORKSPACE_ID, "OTHER-1"));

        receiver.handle(TOKEN, payload("OTHER"));

        assertThat(store.containsKey(JiraIssueDetailService.cacheKey(WORKSPACE_ID, "OTHER-1"))).isFalse();
    }

    @Test
    @DisplayName("이슈 상세 캐시는 workspace별로 분리된다")
    void doesNotEvictAnotherWorkspacesIssueDetail() {
        prime(JiraIssueDetailService.cacheKey(99L, "TEAM-1"));

        receiver.handle(TOKEN, payload("TEAM"));

        assertThat(store.containsKey(JiraIssueDetailService.cacheKey(99L, "TEAM-1"))).isTrue();
    }

    @Test
    @DisplayName("★ 무효화한 보드마다 SSE 이벤트(jira.board.updated)를 발행한다")
    void publishesBoardUpdatedForAffectedBoards() {
        // payload("TEAM"): TEAM_BOARD(프로젝트 일치) + NO_PROJECT_BOARD(프로젝트 미상 → fail-open) 둘 다 무효화된다.
        receiver.handle(TOKEN, payload("TEAM"));

        org.mockito.ArgumentCaptor<JiraBoardUpdated> captor =
                org.mockito.ArgumentCaptor.forClass(JiraBoardUpdated.class);
        org.mockito.Mockito.verify(eventBus, org.mockito.Mockito.times(2)).publish(captor.capture());

        assertThat(captor.getAllValues())
                .extracting(JiraBoardUpdated::boardId)
                .containsExactlyInAnyOrder(TEAM_BOARD, NO_PROJECT_BOARD);
        assertThat(captor.getAllValues()).allSatisfy(event -> {
            assertThat(event.workspaceId()).isEqualTo(WORKSPACE_ID);
            assertThat(event.action()).isEqualTo("jira:issue_updated");
        });
    }
}
