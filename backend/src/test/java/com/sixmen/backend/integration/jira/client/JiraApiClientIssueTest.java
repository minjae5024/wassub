package com.sixmen.backend.integration.jira.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.jira.cache.FakeCacheStore;
import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraTransitionsResponse;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import com.sixmen.backend.integration.jira.service.JiraAccessContext;
import com.sixmen.backend.integration.jira.service.JiraRateLimitGuard;
import com.sixmen.backend.integration.jira.service.JiraWorkspaceConnectionService;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * 이슈 상세·전이 호출.
 *
 * <p>이 호출들은 Agile(<code>/rest/agile/1.0</code>)이 아니라 플랫폼 REST v3에 있다. 경로를
 * 틀리면 404가 나므로 URL을 고정한다. 전이 실행은 이 클라이언트의 <b>유일한 쓰기</b>이며,
 * 조회와 같은 401 재시도·오류 변환 정책을 타야 한다.
 */
class JiraApiClientIssueTest {

    private static final Long USER_ID = 1L;
    private static final String API_BASE = "https://api.atlassian.com";
    private static final String ISSUE_BASE = API_BASE + "/ex/jira/cloud-1/rest/api/3/issue/SCRUM-24";
    private static final JiraAccessContext CONTEXT =
            new JiraAccessContext("access-1", "cloud-1", "https://example.atlassian.net");

    private static final String ISSUE_WITH_LINK = """
            {
              "key": "SCRUM-24",
              "fields": {
                "summary": "대시보드 Jira API 연동",
                "status": { "name": "To Do", "statusCategory": { "key": "new", "name": "할 일" } },
                "issuelinks": [
                  {
                    "id": "10234",
                    "type": { "name": "Blocks", "inward": "is blocked by", "outward": "blocks" },
                    "inwardIssue": {
                      "key": "SCRUM-21",
                      "fields": {
                        "summary": "Jira OAuth 인증 구현",
                        "status": { "name": "In Progress", "statusCategory": { "key": "indeterminate", "name": "진행 중" } }
                      }
                    }
                  }
                ]
              }
            }
            """;

    private static final String TRANSITIONS = """
            {
              "transitions": [
                { "id": "21", "name": "In Progress",
                  "to": { "name": "In Progress", "statusCategory": { "key": "indeterminate", "name": "진행 중" } } }
              ]
            }
            """;

    private MockRestServiceServer server;
    private JiraWorkspaceConnectionService tokenService;
    private JiraApiClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(API_BASE);
        server = MockRestServiceServer.bindTo(builder).build();

        tokenService = mock(JiraWorkspaceConnectionService.class);
        when(tokenService.accessContext(anyLong())).thenReturn(CONTEXT);
        when(tokenService.forceRefresh(anyLong())).thenReturn(CONTEXT);

        client = new JiraApiClient(builder.build(), tokenService, new JiraRateLimitGuard(new FakeCacheStore()));
    }

    @Test
    @DisplayName("이슈 상세는 REST v3 경로로 호출하고 issuelinks를 역직렬화한다")
    void fetchesIssueDetailWithLinks() {
        server.expect(requestTo(Matchers.startsWith(ISSUE_BASE + "?fields=")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer access-1"))
                .andRespond(withSuccess(ISSUE_WITH_LINK, MediaType.APPLICATION_JSON));

        JiraIssuesResponse.Issue issue = client.issueDetail(USER_ID, "SCRUM-24", "summary,status,issuelinks");

        assertThat(issue.key()).isEqualTo("SCRUM-24");
        assertThat(issue.fields().issuelinks()).hasSize(1);

        JiraIssuesResponse.IssueLink link = issue.fields().issuelinks().getFirst();
        assertThat(link.id()).isEqualTo("10234");
        assertThat(link.type().inward()).isEqualTo("is blocked by");
        // 링크 대상의 상태까지 함께 오므로 추가 조회 없이 availability를 계산할 수 있다.
        assertThat(link.inwardIssue().fields().status().statusCategory().key()).isEqualTo("indeterminate");
        assertThat(link.outwardIssue()).isNull();
    }

    @Test
    @DisplayName("전이 목록은 to.statusCategory.key까지 읽는다")
    void fetchesTransitions() {
        server.expect(requestTo(Matchers.startsWith(ISSUE_BASE + "/transitions")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(TRANSITIONS, MediaType.APPLICATION_JSON));

        JiraTransitionsResponse response = client.availableTransitions(USER_ID, "SCRUM-24");

        assertThat(response.transitionsOrEmpty()).hasSize(1);
        assertThat(response.transitionsOrEmpty().getFirst().id()).isEqualTo("21");
        assertThat(response.transitionsOrEmpty().getFirst().to().statusCategory().key())
                .isEqualTo("indeterminate");
    }

    @Test
    @DisplayName("★ 전이 실행은 POST로 transition.id를 보낸다")
    void appliesTransitionWithPost() {
        server.expect(requestTo(ISSUE_BASE + "/transitions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer access-1"))
                .andExpect(content().json("{\"transition\":{\"id\":\"21\"}}"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        client.applyTransition(USER_ID, "SCRUM-24", "21");

        server.verify();
    }

    @Test
    @DisplayName("★ 쓰기(POST)도 401이면 토큰 갱신 후 1회 재시도한다")
    void retriesWriteOnceAfterUnauthorized() {
        server.expect(anything()).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        server.expect(anything()).andRespond(withStatus(HttpStatus.NO_CONTENT));

        client.applyTransition(USER_ID, "SCRUM-24", "21");

        verify(tokenService, times(1)).forceRefresh(USER_ID);
        server.verify();
    }

    @Test
    @DisplayName("전이에 필수 입력이 걸려 있으면(400) 그대로 400으로 변환한다")
    void translatesBadRequest() {
        server.expect(anything()).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> client.applyTransition(USER_ID, "SCRUM-24", "21"))
                .isInstanceOf(JiraApiException.class)
                .satisfies(e -> assertThat(((JiraApiException) e).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    @DisplayName("전이 권한이 없으면 403으로 변환한다")
    void translatesForbidden() {
        server.expect(anything()).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> client.applyTransition(USER_ID, "SCRUM-24", "21"))
                .isInstanceOf(JiraApiException.class)
                .satisfies(e -> assertThat(((JiraApiException) e).getStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));
    }
}
