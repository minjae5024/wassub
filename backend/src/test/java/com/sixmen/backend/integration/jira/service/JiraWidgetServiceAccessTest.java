package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jira.cache.FakeCacheStore;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraBoardsResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraSprintsResponse;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

/**
 * 보드 접근 권한 확인.
 *
 * <p>위젯 캐시는 boardId 단위라 사용자 간에 공유된다. 확인이 빠지면 <b>캐시가 채워져 있는 동안
 * 권한 없는 사용자도 남의 보드 데이터를 받는다.</b> 캐시가 없을 때는 요청자 토큰으로 호출해
 * 403이 나던 것이 캐시 히트만으로 통과해 버리는, 캐시 도입이 만들어낸 구멍이다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JiraWidgetServiceAccessTest {

    private static final Long ALLOWED_USER = 1L;
    private static final Long OUTSIDER = 2L;
    private static final long BOARD_ID = 14357L;

    @Mock
    private JiraApiClient apiClient;
    @Mock
    private JiraEventLogService eventLogService;

    private FakeCacheStore store;
    private JiraWidgetService widgetService;

    @BeforeEach
    void setUp() {
        store = new FakeCacheStore();
        SingleFlightCache cache = new SingleFlightCache(store, new ObjectMapper());
        widgetService = new JiraWidgetService(
                apiClient, cache, eventLogService, new JiraBoardAccessGuard(apiClient, cache));

        // 권한 있는 사용자만 board 조회에 성공한다.
        when(apiClient.board(eq(ALLOWED_USER), anyLong()))
                .thenReturn(new JiraBoardsResponse.Board(BOARD_ID, "S15P11A502 보드", "scrum", null));
        when(apiClient.board(eq(OUTSIDER), anyLong()))
                .thenThrow(JiraApiException.forbidden());

        // 활성 스프린트 없음 → 빈 응답으로 단순화 (이 테스트의 관심사는 권한이다)
        when(apiClient.activeSprints(anyLong(), anyLong()))
                .thenReturn(new JiraSprintsResponse(List.of()));
        when(apiClient.boardIssues(anyLong(), anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(new JiraIssuesResponse(0, 8, 0, List.of()));
    }

    @Test
    @DisplayName("권한 있는 사용자는 정상 조회된다")
    void allowsUserWithAccess() {
        assertThat(widgetService.sprintDashboard(ALLOWED_USER, BOARD_ID).hasActiveSprint()).isFalse();
    }

    @Test
    @DisplayName("권한 없는 사용자는 403을 받는다")
    void rejectsUserWithoutAccess() {
        assertThatThrownBy(() -> widgetService.sprintDashboard(OUTSIDER, BOARD_ID))
                .isInstanceOf(JiraApiException.class)
                .satisfies(e -> assertThat(((JiraApiException) e).getStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("★ 다른 사용자가 채운 캐시를 권한 없는 사용자가 읽지 못한다")
    void outsiderCannotReadCacheFilledByAnotherUser() {
        // 권한 있는 사용자가 먼저 캐시를 채운다.
        widgetService.sprintDashboard(ALLOWED_USER, BOARD_ID);
        assertThat(store.containsKey("jira:w:" + ALLOWED_USER + ":" + BOARD_ID + ":sprint")).isTrue();

        // 캐시가 채워져 있어도 권한 확인에서 막혀야 한다.
        assertThatThrownBy(() -> widgetService.sprintDashboard(OUTSIDER, BOARD_ID))
                .isInstanceOf(JiraApiException.class);
    }

    @Test
    @DisplayName("★ 같은 boardId에 접근 가능한 사용자도 위젯 캐시는 서로 분리된다")
    void widgetCacheIsIsolatedByOwner() {
        when(apiClient.board(eq(OUTSIDER), anyLong()))
                .thenReturn(new JiraBoardsResponse.Board(BOARD_ID, "다른 사이트의 보드", "scrum", null));

        widgetService.sprintDashboard(ALLOWED_USER, BOARD_ID);
        widgetService.sprintDashboard(OUTSIDER, BOARD_ID);

        assertThat(store.containsKey(
                "jira:w:" + ALLOWED_USER + ":" + BOARD_ID + ":sprint")).isTrue();
        assertThat(store.containsKey(
                "jira:w:" + OUTSIDER + ":" + BOARD_ID + ":sprint")).isTrue();
    }

    @Test
    @DisplayName("권한 확인 결과는 사용자별로 캐시된다 (매 호출마다 Jira를 부르지 않는다)")
    void cachesAccessCheckPerUser() {
        widgetService.sprintDashboard(ALLOWED_USER, BOARD_ID);
        widgetService.activities(ALLOWED_USER, BOARD_ID);
        widgetService.dueIssues(ALLOWED_USER, BOARD_ID);

        verify(apiClient, times(1)).board(ALLOWED_USER, BOARD_ID);
    }

    @Test
    @DisplayName("권한 확인 실패는 캐시하지 않는다 (권한이 생기면 즉시 반영)")
    void doesNotCacheAccessFailure() {
        assertThatThrownBy(() -> widgetService.sprintDashboard(OUTSIDER, BOARD_ID))
                .isInstanceOf(JiraApiException.class);

        assertThat(store.containsKey("jira:access:" + OUTSIDER + ":" + BOARD_ID)).isFalse();

        // 권한이 생기면 다음 호출에서 통과한다.
        when(apiClient.board(eq(OUTSIDER), anyLong()))
                .thenReturn(new JiraBoardsResponse.Board(BOARD_ID, "S15P11A502 보드", "scrum", null));
        assertThat(widgetService.sprintDashboard(OUTSIDER, BOARD_ID)).isNotNull();
    }

    @Test
    @DisplayName("권한 확인 캐시는 사용자별로 분리된다")
    void accessCacheIsKeyedByUser() {
        widgetService.sprintDashboard(ALLOWED_USER, BOARD_ID);

        assertThat(store.containsKey("jira:access:" + ALLOWED_USER + ":" + BOARD_ID)).isTrue();
        assertThat(store.containsKey("jira:access:" + OUTSIDER + ":" + BOARD_ID)).isFalse();
    }

    @Test
    @DisplayName("activities·due-issues도 권한 확인을 거친다")
    void allWidgetEndpointsCheckAccess() {
        assertThatThrownBy(() -> widgetService.activities(OUTSIDER, BOARD_ID))
                .isInstanceOf(JiraApiException.class);
        assertThatThrownBy(() -> widgetService.dueIssues(OUTSIDER, BOARD_ID))
                .isInstanceOf(JiraApiException.class);

        // 권한에서 막혔으므로 실제 데이터 조회는 시도조차 하지 않는다.
        verify(apiClient, never()).boardIssues(eq(OUTSIDER), anyLong(), anyString(), anyString(), anyInt());
    }
}
