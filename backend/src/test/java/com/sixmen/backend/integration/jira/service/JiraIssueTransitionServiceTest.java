package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.jira.cache.FakeCacheStore;
import com.sixmen.backend.integration.jira.cache.JiraCacheRevalidator;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraBoardsResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraTransitionsResponse;
import com.sixmen.backend.integration.jira.dto.MyWorkIssueResponse;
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
 * 칸반 드래그 상태 변경.
 *
 * <p>Jira는 상태를 직접 설정할 수 없고 전이로만 바꾼다. "목표 카테고리 → 전이" 해석이 이 기능의
 * 핵심이며, 잘못 고르면 카드가 엉뚱한 열로 간다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JiraIssueTransitionServiceTest {

    private static final Long USER_ID = 1L;
    private static final long BOARD_ID = 14357L;
    private static final String ISSUE_KEY = "SCRUM-24";

    @Mock
    private JiraApiClient apiClient;

    private JiraIssueTransitionService transitionService;
    private JiraMyWorkService myWorkService;
    private JiraIssueDetailService detailService;
    private FakeCacheStore store;

    @BeforeEach
    void setUp() {
        store = new FakeCacheStore();
        SingleFlightCache cache = new SingleFlightCache(store, new ObjectMapper(), new JiraCacheRevalidator());
        JiraWorkspaceConnectionService connectionService =
                org.mockito.Mockito.mock(JiraWorkspaceConnectionService.class);
        when(connectionService.resolveWorkspaceId(anyLong())).thenReturn(5L);
        JiraBoardAccessGuard guard = new JiraBoardAccessGuard(apiClient, cache, connectionService, org.mockito.Mockito.mock(JiraWebhookRegistry.class));
        myWorkService = new JiraMyWorkService(apiClient, guard, cache,
                org.mockito.Mockito.mock(JiraMemberAccountResolver.class), event -> {
                });
        detailService = new JiraIssueDetailService(apiClient, cache, connectionService);
        transitionService = new JiraIssueTransitionService(apiClient, guard, myWorkService, detailService);

        when(apiClient.board(anyLong(), anyLong())).thenReturn(
                new JiraBoardsResponse.Board(BOARD_ID, "보드", "scrum", null));
    }

    private static JiraIssuesResponse.Issue issueWithCategory(String categoryKey, String statusName) {
        return new JiraIssuesResponse.Issue(ISSUE_KEY, new JiraIssuesResponse.Fields(
                "대시보드 Jira API 연동",
                new JiraIssuesResponse.Status(statusName, new JiraIssuesResponse.StatusCategory(categoryKey, statusName)),
                null, new JiraIssuesResponse.Named("High"), null, null, null, null));
    }

    private static JiraTransitionsResponse.Transition transition(String id, String name, String categoryKey) {
        return new JiraTransitionsResponse.Transition(id, name,
                new JiraTransitionsResponse.To(name, new JiraIssuesResponse.StatusCategory(categoryKey, name)));
    }

    @Test
    @DisplayName("목표 카테고리로 가는 전이를 찾아 적용한다")
    void appliesTransitionMatchingTargetCategory() {
        when(apiClient.issueDetail(anyLong(), anyString(), anyString()))
                .thenReturn(issueWithCategory("new", "To Do"), issueWithCategory("indeterminate", "In Progress"));
        when(apiClient.availableTransitions(anyLong(), anyString())).thenReturn(
                new JiraTransitionsResponse(List.of(
                        transition("11", "Done", "done"),
                        transition("21", "In Progress", "indeterminate"))));

        MyWorkIssueResponse card = transitionService.moveToCategory(USER_ID, BOARD_ID, ISSUE_KEY, "indeterminate");

        verify(apiClient).applyTransition(USER_ID, ISSUE_KEY, "21");
        assertThat(card.statusCategory()).isEqualTo("indeterminate");
        assertThat(card.statusName()).isEqualTo("In Progress");
    }

    @Test
    @DisplayName("★ 이미 그 열에 있으면 Jira를 부르지 않는다 (같은 열 재정렬)")
    void doesNothingWhenAlreadyInTargetCategory() {
        when(apiClient.issueDetail(anyLong(), anyString(), anyString()))
                .thenReturn(issueWithCategory("indeterminate", "In Progress"));

        MyWorkIssueResponse card = transitionService.moveToCategory(USER_ID, BOARD_ID, ISSUE_KEY, "indeterminate");

        verify(apiClient, never()).availableTransitions(anyLong(), anyString());
        verify(apiClient, never()).applyTransition(anyLong(), anyString(), anyString());
        assertThat(card.statusCategory()).isEqualTo("indeterminate");
    }

    @Test
    @DisplayName("★ 목표 열로 가는 전이가 없으면 409다 (워크플로 제약)")
    void conflictsWhenNoTransitionReachesTarget() {
        when(apiClient.issueDetail(anyLong(), anyString(), anyString()))
                .thenReturn(issueWithCategory("new", "To Do"));
        when(apiClient.availableTransitions(anyLong(), anyString())).thenReturn(
                new JiraTransitionsResponse(List.of(transition("21", "In Progress", "indeterminate"))));

        assertThatThrownBy(() -> transitionService.moveToCategory(USER_ID, BOARD_ID, ISSUE_KEY, "done"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        verify(apiClient, never()).applyTransition(anyLong(), anyString(), anyString());
    }

    @Test
    @DisplayName("같은 카테고리로 가는 전이가 여럿이면 첫 전이를 쓴다")
    void usesFirstTransitionWhenSeveralReachSameCategory() {
        when(apiClient.issueDetail(anyLong(), anyString(), anyString()))
                .thenReturn(issueWithCategory("new", "To Do"), issueWithCategory("indeterminate", "In Review"));
        when(apiClient.availableTransitions(anyLong(), anyString())).thenReturn(
                new JiraTransitionsResponse(List.of(
                        transition("21", "In Progress", "indeterminate"),
                        transition("22", "In Review", "indeterminate"))));

        transitionService.moveToCategory(USER_ID, BOARD_ID, ISSUE_KEY, "indeterminate");

        verify(apiClient).applyTransition(USER_ID, ISSUE_KEY, "21");
    }

    @Test
    @DisplayName("★ 성공하면 내 작업·이슈 상세 캐시를 비운다")
    void evictsCachesAfterTransition() {
        // my-work는 개인화라 userId 키, 이슈 상세는 팀 공유라 workspace(5, setUp 스텁) 키.
        store.set(JiraMyWorkService.cacheKey(USER_ID, BOARD_ID), "{}", java.time.Duration.ofMinutes(1));
        store.set(JiraIssueDetailService.cacheKey(5L, ISSUE_KEY), "{}", java.time.Duration.ofMinutes(1));

        when(apiClient.issueDetail(anyLong(), anyString(), anyString()))
                .thenReturn(issueWithCategory("new", "To Do"), issueWithCategory("done", "Done"));
        when(apiClient.availableTransitions(anyLong(), anyString())).thenReturn(
                new JiraTransitionsResponse(List.of(transition("31", "Done", "done"))));

        transitionService.moveToCategory(USER_ID, BOARD_ID, ISSUE_KEY, "done");

        assertThat(store.containsKey(JiraMyWorkService.cacheKey(USER_ID, BOARD_ID))).isFalse();
        assertThat(store.containsKey(JiraIssueDetailService.cacheKey(5L, ISSUE_KEY))).isFalse();
    }

    @Test
    @DisplayName("보드 접근 권한이 없으면 전이를 시도하지 않는다")
    void rejectsWithoutBoardAccess() {
        when(apiClient.board(anyLong(), anyLong())).thenThrow(JiraApiException.forbidden());

        assertThatThrownBy(() -> transitionService.moveToCategory(USER_ID, BOARD_ID, ISSUE_KEY, "done"))
                .isInstanceOf(JiraApiException.class);

        verify(apiClient, never()).applyTransition(anyLong(), anyString(), anyString());
    }
}
