package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
import com.sixmen.backend.integration.jira.client.dto.JiraSprintsResponse;
import com.sixmen.backend.integration.jira.dto.MyWorkResponse;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 내 작업 칸반 조립.
 *
 * <p>헤더 수치는 <b>스프린트 전체</b>, 카드는 <b>내 이슈</b>라는 두 출처를 섞기 때문에 집계 범위가
 * 뒤바뀌기 쉽다. 여기서 고정한다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JiraMyWorkServiceTest {

    private static final Long USER_ID = 1L;
    private static final long BOARD_ID = 14357L;
    private static final long SPRINT_ID = 99L;

    @Mock
    private JiraApiClient apiClient;
    @Mock
    private JiraMemberAccountResolver accountResolver;

    private JiraMyWorkService myWorkService;
    private FakeCacheStore store;

    @BeforeEach
    void setUp() {
        store = new FakeCacheStore();
        SingleFlightCache cache = new SingleFlightCache(store, new ObjectMapper(), new JiraCacheRevalidator());
        JiraWorkspaceConnectionService connectionService =
                org.mockito.Mockito.mock(JiraWorkspaceConnectionService.class);
        when(connectionService.resolveWorkspaceId(anyLong())).thenReturn(5L);
        myWorkService = new JiraMyWorkService(
                apiClient, new JiraBoardAccessGuard(apiClient, cache, connectionService, org.mockito.Mockito.mock(JiraWebhookRegistry.class)), cache, accountResolver,
                event -> {
                });
        when(accountResolver.resolveAccountId(anyLong())).thenReturn(java.util.Optional.of("acc-1"));

        when(apiClient.board(anyLong(), anyLong())).thenReturn(
                new JiraBoardsResponse.Board(BOARD_ID, "보드", "scrum", null));
        when(apiClient.activeSprints(anyLong(), anyLong())).thenReturn(
                new JiraSprintsResponse(List.of(new JiraSprintsResponse.Sprint(
                        SPRINT_ID, "Sprint 3", "active", "", "2026-07-22T00:00:00.000Z",
                        "2026-08-02T09:00:00.000Z"))));
    }

    private static JiraIssuesResponse.Issue issue(String key, String categoryKey) {
        return new JiraIssuesResponse.Issue(key, new JiraIssuesResponse.Fields(
                key + " 요약",
                new JiraIssuesResponse.Status("To Do", new JiraIssuesResponse.StatusCategory(categoryKey, "할 일")),
                new JiraIssuesResponse.User("acc-1", "홍길동", null),
                new JiraIssuesResponse.Named("High"),
                null, null, "2026-07-29", null));
    }

    @Test
    @DisplayName("활성 스프린트가 없으면 sprint=null과 빈 목록이다 (오류가 아니다)")
    void returnsNullSprintWhenNoActiveSprint() {
        when(apiClient.activeSprints(anyLong(), anyLong())).thenReturn(new JiraSprintsResponse(List.of()));

        MyWorkResponse response = myWorkService.myWork(USER_ID, BOARD_ID);

        assertThat(response.sprint()).isNull();
        assertThat(response.issues()).isEmpty();
    }

    @Test
    @DisplayName("★ 진행률은 스프린트 전체 기준이고 카드는 내 이슈만 담는다")
    void summaryCountsWholeSprintButCardsAreMineOnly() {
        when(apiClient.allSprintIssues(anyLong(), anyLong())).thenReturn(List.of(
                issue("SCRUM-1", "done"), issue("SCRUM-2", "done"),
                issue("SCRUM-3", "new"), issue("SCRUM-4", "indeterminate")));
        when(apiClient.boardIssues(anyLong(), anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(new JiraIssuesResponse(0, 50, 1, List.of(issue("SCRUM-3", "new"))));

        MyWorkResponse response = myWorkService.myWork(USER_ID, BOARD_ID);

        assertThat(response.sprint().totalIssueCount()).isEqualTo(4);
        assertThat(response.sprint().doneIssueCount()).isEqualTo(2);
        assertThat(response.issues()).hasSize(1);
        assertThat(response.issues().getFirst().key()).isEqualTo("SCRUM-3");
    }

    @Test
    @DisplayName("완료는 상태명이 아니라 statusCategory=done으로 센다")
    void countsDoneByCategoryOnly() {
        when(apiClient.allSprintIssues(anyLong(), anyLong())).thenReturn(List.of(
                new JiraIssuesResponse.Issue("SCRUM-1", new JiraIssuesResponse.Fields(
                        "완료처럼 보이는 이슈",
                        // 이름은 "Done"이지만 카테고리는 진행 중이다.
                        new JiraIssuesResponse.Status("Done", new JiraIssuesResponse.StatusCategory("indeterminate", "진행 중")),
                        null, null, null, null, null, null))));
        when(apiClient.boardIssues(anyLong(), anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(new JiraIssuesResponse(0, 50, 0, List.of()));

        assertThat(myWorkService.myWork(USER_ID, BOARD_ID).sprint().doneIssueCount()).isZero();
    }

    @Test
    @DisplayName("내 이슈 조회는 요청 멤버의 accountId로 질의하고 Done을 제외하지 않는다")
    void usesAccountIdJqlWithoutExcludingDone() {
        when(apiClient.allSprintIssues(anyLong(), anyLong())).thenReturn(List.of());
        when(apiClient.boardIssues(anyLong(), anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(new JiraIssuesResponse(0, 50, 0, List.of()));

        myWorkService.myWork(USER_ID, BOARD_ID);

        ArgumentCaptor<String> jql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> fields = ArgumentCaptor.forClass(String.class);
        verify(apiClient).boardIssues(eq(USER_ID), eq(BOARD_ID), jql.capture(), fields.capture(), anyInt());

        // 팀 공유 토큰이라 currentUser()가 아니라 그 멤버의 accountId로 좁힌다.
        assertThat(jql.getValue()).contains("assignee = \"acc-1\"");
        assertThat(jql.getValue()).doesNotContain("currentUser()");
        // Done 카드가 사라지면 칸반의 Done 열이 늘 빈다.
        assertThat(jql.getValue()).doesNotContain("statusCategory != Done");
        // availability를 추가 호출 없이 계산하려면 링크가 함께 와야 한다.
        assertThat(fields.getValue()).contains("issuelinks");
    }

    @Test
    @DisplayName("accountId를 해석하지 못하면 스프린트 요약은 유지하되 내 카드는 빈 목록이다")
    void returnsEmptyIssuesWhenAccountIdUnresolved() {
        when(accountResolver.resolveAccountId(anyLong())).thenReturn(java.util.Optional.empty());
        when(apiClient.allSprintIssues(anyLong(), anyLong())).thenReturn(List.of());

        MyWorkResponse response = myWorkService.myWork(USER_ID, BOARD_ID);

        assertThat(response.sprint()).isNotNull();
        assertThat(response.issues()).isEmpty();
        // accountId가 없으면 내 이슈 조회 자체를 하지 않는다.
        verify(apiClient, never()).boardIssues(anyLong(), anyLong(), anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("스프린트 종료일은 yyyy-MM-dd로 내려준다")
    void formatsEndDateAsLocalDate() {
        when(apiClient.allSprintIssues(anyLong(), anyLong())).thenReturn(List.of());
        when(apiClient.boardIssues(anyLong(), anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(new JiraIssuesResponse(0, 50, 0, List.of()));

        assertThat(myWorkService.myWork(USER_ID, BOARD_ID).sprint().endDate()).isEqualTo("2026-08-02");
    }

    @Test
    @DisplayName("보드 접근 권한이 없으면 데이터를 조회하지 않는다")
    void rejectsWithoutBoardAccess() {
        when(apiClient.board(anyLong(), anyLong())).thenThrow(JiraApiException.forbidden());

        assertThatThrownBy(() -> myWorkService.myWork(USER_ID, BOARD_ID))
                .isInstanceOf(JiraApiException.class);

        verify(apiClient, never()).boardIssues(anyLong(), anyLong(), anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("캐시는 사용자·보드별로 분리된다")
    void cacheIsScopedByUserAndBoard() {
        when(apiClient.allSprintIssues(anyLong(), anyLong())).thenReturn(List.of());
        when(apiClient.boardIssues(anyLong(), anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(new JiraIssuesResponse(0, 50, 0, List.of()));

        myWorkService.myWork(USER_ID, BOARD_ID);

        assertThat(store.containsKey("jira:w:" + USER_ID + ":" + BOARD_ID + ":my-work")).isTrue();
        assertThat(store.containsKey("jira:w:2:" + BOARD_ID + ":my-work")).isFalse();
    }
}
