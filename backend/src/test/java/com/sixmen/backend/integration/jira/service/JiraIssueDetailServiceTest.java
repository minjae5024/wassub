package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jira.cache.FakeCacheStore;
import com.sixmen.backend.integration.jira.cache.JiraCacheRevalidator;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.dto.JiraIssueDetailResponse;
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
 * 이슈 상세와 선행 작업 조립.
 *
 * <p>dependency는 {@code issue}와 <b>필드 셋이 다르다</b>(issueKey/linkId/relationType 포함,
 * 담당자·마감일 제외). 프론트 계약이라 여기서 고정한다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JiraIssueDetailServiceTest {

    private static final Long USER_ID = 1L;
    private static final long WORKSPACE_ID = 5L;
    private static final String ISSUE_KEY = "SCRUM-24";

    @Mock
    private JiraApiClient apiClient;
    @Mock
    private JiraWorkspaceConnectionService connectionService;

    private JiraIssueDetailService detailService;
    private FakeCacheStore store;

    @BeforeEach
    void setUp() {
        store = new FakeCacheStore();
        detailService = new JiraIssueDetailService(
                apiClient, new SingleFlightCache(store, new ObjectMapper(), new JiraCacheRevalidator()), connectionService);
        when(connectionService.resolveWorkspaceId(anyLong())).thenReturn(WORKSPACE_ID);
    }

    private static JiraIssuesResponse.Issue counterpart(String key, String categoryKey, String statusName) {
        return new JiraIssuesResponse.Issue(key, new JiraIssuesResponse.Fields(
                "Jira OAuth 인증 구현",
                new JiraIssuesResponse.Status(statusName, new JiraIssuesResponse.StatusCategory(categoryKey, statusName)),
                null, new JiraIssuesResponse.Named("High"), null, null, null, null));
    }

    private static JiraIssuesResponse.Issue issueWithLink(JiraIssuesResponse.IssueLink link) {
        return new JiraIssuesResponse.Issue(ISSUE_KEY, new JiraIssuesResponse.Fields(
                "대시보드 Jira API 연동",
                new JiraIssuesResponse.Status("To Do", new JiraIssuesResponse.StatusCategory("new", "할 일")),
                new JiraIssuesResponse.User("acc-1", "홍길동", null),
                new JiraIssuesResponse.Named("High"),
                null, null, "2026-07-29",
                link == null ? List.of() : List.of(link)));
    }

    @Test
    @DisplayName("이슈 기본 정보를 명세 필드로 매핑한다")
    void mapsIssueSummary() {
        when(apiClient.issueDetail(anyLong(), anyString(), anyString())).thenReturn(issueWithLink(null));

        JiraIssueDetailResponse.IssueSummary issue = detailService.detail(USER_ID, ISSUE_KEY).issue();

        assertThat(issue.key()).isEqualTo(ISSUE_KEY);
        assertThat(issue.statusName()).isEqualTo("To Do");
        assertThat(issue.statusCategory()).isEqualTo("new");
        assertThat(issue.priority()).isEqualTo("High");
        assertThat(issue.assigneeDisplayName()).isEqualTo("홍길동");
        assertThat(issue.dueDate()).isEqualTo("2026-07-29");
    }

    @Test
    @DisplayName("★ dependency는 issueKey·linkId·relationType을 담는다")
    void mapsDependencyContract() {
        var link = new JiraIssuesResponse.IssueLink("10234",
                new JiraIssuesResponse.LinkType("Blocks", "is blocked by", "blocks"),
                counterpart("SCRUM-21", "indeterminate", "In Progress"), null);
        when(apiClient.issueDetail(anyLong(), anyString(), anyString())).thenReturn(issueWithLink(link));

        JiraIssueDetailResponse response = detailService.detail(USER_ID, ISSUE_KEY);

        assertThat(response.dependencies()).hasSize(1);
        JiraIssueDetailResponse.Dependency dependency = response.dependencies().getFirst();
        assertThat(dependency.linkId()).isEqualTo("10234");
        assertThat(dependency.issueKey()).isEqualTo("SCRUM-21");
        assertThat(dependency.statusCategory()).isEqualTo("indeterminate");
        assertThat(dependency.relationType()).isEqualTo("blocking");
        assertThat(response.availability()).isEqualTo("blocked");
    }

    @Test
    @DisplayName("선행 관계가 없으면 빈 목록과 ready다")
    void returnsReadyWithoutDependencies() {
        when(apiClient.issueDetail(anyLong(), anyString(), anyString())).thenReturn(issueWithLink(null));

        JiraIssueDetailResponse response = detailService.detail(USER_ID, ISSUE_KEY);

        assertThat(response.dependencies()).isEmpty();
        assertThat(response.availability()).isEqualTo("ready");
    }

    @Test
    @DisplayName("issuelinks를 함께 요청한다 (추가 조회 없이 선행 관계를 채운다)")
    void requestsIssueLinksField() {
        when(apiClient.issueDetail(anyLong(), anyString(), anyString())).thenReturn(issueWithLink(null));

        detailService.detail(USER_ID, ISSUE_KEY);

        ArgumentCaptor<String> fields = ArgumentCaptor.forClass(String.class);
        verify(apiClient).issueDetail(eq(USER_ID), eq(ISSUE_KEY), fields.capture());
        assertThat(fields.getValue()).contains("issuelinks");
    }

    @Test
    @DisplayName("캐시는 workspace·이슈별로 분리되고 두 번째 호출은 Jira를 부르지 않는다")
    void cachesPerWorkspaceAndIssue() {
        when(apiClient.issueDetail(anyLong(), anyString(), anyString())).thenReturn(issueWithLink(null));

        detailService.detail(USER_ID, ISSUE_KEY);
        detailService.detail(USER_ID, ISSUE_KEY);

        verify(apiClient, times(1)).issueDetail(eq(USER_ID), eq(ISSUE_KEY), anyString());
        // 상세는 팀 공유라 workspace 단위로 캐시된다.
        assertThat(store.containsKey("jira:detail:" + WORKSPACE_ID + ":" + ISSUE_KEY)).isTrue();
        assertThat(store.containsKey("jira:detail:999:" + ISSUE_KEY)).isFalse();
    }
}
