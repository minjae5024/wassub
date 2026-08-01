package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jira.cache.FakeCacheStore;
import com.sixmen.backend.integration.jira.cache.JiraCacheRevalidator;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraBoardsResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.dto.ActivityItem;
import com.sixmen.backend.integration.jira.entity.JiraIssueEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * W4 활동 피드의 출처 전환. (5단계)
 *
 * <p>이벤트 로그는 웹훅을 켠 날부터 쌓이므로, 충분히 모이기 전에는 REST를 계속 써야 한다.
 * 전환이 너무 이르면 피드가 1~2줄로 비어 보인다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JiraActivityFeedTest {

    private static final Long USER_ID = 1L;
    private static final long WORKSPACE_ID = 5L;   // guard.resolveWorkspaceId 스텁과 일치
    private static final long BOARD_ID = 14357L;
    private static final String PROJECT_KEY = "S15P11A502";

    @Mock
    private JiraApiClient apiClient;
    @Mock
    private JiraEventLogService eventLogService;

    private FakeCacheStore store;
    private JiraWidgetService widgetService;

    @BeforeEach
    void setUp() {
        store = new FakeCacheStore();
        SingleFlightCache cache = new SingleFlightCache(store, new ObjectMapper(), new JiraCacheRevalidator());
        JiraWorkspaceConnectionService connectionService =
                org.mockito.Mockito.mock(JiraWorkspaceConnectionService.class);
        when(connectionService.resolveWorkspaceId(anyLong())).thenReturn(5L);
        widgetService = new JiraWidgetService(
                apiClient, cache, eventLogService, new JiraBoardAccessGuard(apiClient, cache, connectionService, org.mockito.Mockito.mock(JiraWebhookRegistry.class)),
                event -> {
                });

        when(apiClient.board(anyLong(), anyLong())).thenReturn(new JiraBoardsResponse.Board(
                BOARD_ID, "보드", "scrum",
                new JiraBoardsResponse.Location("S15P11A502", PROJECT_KEY)));

        when(apiClient.boardIssues(anyLong(), anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(new JiraIssuesResponse(0, 8, 1, List.of(
                        new JiraIssuesResponse.Issue("S15P11A502-4", new JiraIssuesResponse.Fields(
                                "로그인 페이지",
                                new JiraIssuesResponse.Status("완료",
                                        new JiraIssuesResponse.StatusCategory("done", "완료")),
                                null, null, null, "2026-07-22T13:29:40.677+0900", null, null)))));
    }

    private List<JiraIssueEvent> events(int count) {
        List<JiraIssueEvent> events = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            events.add(JiraIssueEvent.builder()
                    .workspaceId(USER_ID)
                    .projectKey(PROJECT_KEY)
                    .issueKey("S15P11A502-" + i)
                    .issueSummary("이슈 " + i)
                    .eventType("jira:issue_updated")
                    .actorName("이민재")
                    .changeField("status")
                    .fromValue("진행 중")
                    .toValue("완료")
                    .occurredAt(Instant.parse("2026-07-22T05:00:00Z"))
                    .build());
        }
        return events;
    }

    @Test
    @DisplayName("이벤트가 없으면 REST로 폴백한다 (웹훅 도입 전)")
    void fallsBackToRestWhenNoEvents() {
        when(eventLogService.countFor(WORKSPACE_ID, PROJECT_KEY)).thenReturn(0L);

        List<ActivityItem> items = widgetService.activities(USER_ID, BOARD_ID);

        assertThat(items).hasSize(1);
        assertThat(items.getFirst().key()).isEqualTo("S15P11A502-4");
        assertThat(items.getFirst().actor()).isNull();
        assertThat(items.getFirst().statusCategory()).isEqualTo("done");
        verify(eventLogService, never()).recentEvents(anyLong(), anyString(), anyInt());
    }

    @Test
    @DisplayName("★ 이벤트가 충분히 쌓이면 변경자·전후 값이 담긴 피드로 바뀐다")
    void switchesToEventLogWhenEnoughEvents() {
        when(eventLogService.countFor(WORKSPACE_ID, PROJECT_KEY)).thenReturn(20L);
        when(eventLogService.recentEvents(WORKSPACE_ID, PROJECT_KEY, 8)).thenReturn(events(8));

        List<ActivityItem> items = widgetService.activities(USER_ID, BOARD_ID);

        assertThat(items).hasSize(8);
        ActivityItem first = items.getFirst();
        assertThat(first.actor()).isEqualTo("이민재");
        assertThat(first.changeField()).isEqualTo("status");
        assertThat(first.from()).isEqualTo("진행 중");
        assertThat(first.to()).isEqualTo("완료");
        // 상태 배지를 계속 보여줄 수 있도록 변경 후 값을 statusName으로 쓴다.
        assertThat(first.statusName()).isEqualTo("완료");

        // 이벤트 로그를 쓸 때는 Jira를 부르지 않는다.
        verify(apiClient, never()).boardIssues(anyLong(), anyLong(), anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("REST 출처든 이벤트 출처든 기존 필드는 항상 채워진다 (프론트 계약 유지)")
    void keepsLegacyFieldsInBothSources() {
        when(eventLogService.countFor(WORKSPACE_ID, PROJECT_KEY)).thenReturn(0L);
        ActivityItem fromRest = widgetService.activities(USER_ID, BOARD_ID).getFirst();

        store.delete("jira:w:5:" + BOARD_ID + ":activity");  // 팀 위젯 캐시는 workspace(5) 단위
        when(eventLogService.countFor(WORKSPACE_ID, PROJECT_KEY)).thenReturn(20L);
        when(eventLogService.recentEvents(WORKSPACE_ID, PROJECT_KEY, 8)).thenReturn(events(8));
        ActivityItem fromEvent = widgetService.activities(USER_ID, BOARD_ID).getFirst();

        for (ActivityItem item : List.of(fromRest, fromEvent)) {
            assertThat(item.key()).isNotBlank();
            assertThat(item.summary()).isNotBlank();
            assertThat(item.updated()).isNotBlank();
        }
    }
}
