package com.sixmen.backend.integration.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import java.io.IOException;
import java.net.URI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GitLabProjectDashboardClientTest {

    private static final String ACCESS_TOKEN = "gitlab-at";
    private static final long PROJECT_ID = 502L;

    private MockRestServiceServer server;
    private GitLabProjectDashboardClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GitLabProjectDashboardClient(builder, "https://lab.ssafy.com/api/v4");
    }

    @Test
    @DisplayName("프로젝트 대시보드 client_이벤트 조회_인증 헤더와 쿼리를 포함해 요청한다")
    void events_requestContract_sendsAuthorizedPagedRequest() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/events?action=pushed&page=1&per_page=20")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
                .andRespond(withSuccess("[{\"id\":1,\"action_name\":\"pushed to\"}]", MediaType.APPLICATION_JSON));

        GitLabPageResult<GitLabProjectDashboardClient.GitLabProjectEventRecord> result = client.events(
                ACCESS_TOKEN,
                PROJECT_ID,
                "pushed",
                null,
                null,
                null,
                null,
                1,
                20
        );

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).eventId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("프로젝트 대시보드 client_멤버 페이지 헤더_페이지 정보를 함께 반환한다")
    void members_pageHeaders_returnsPageMetadata() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Page", "1");
        headers.add("X-Per-Page", "100");
        headers.add("X-Total", "1");
        headers.add("X-Total-Pages", "1");
        headers.add("X-Next-Page", "");

        server.expect(requestTo(URI.create("https://lab.ssafy.com/api/v4/projects/502/members?page=1&per_page=100")))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
                .andRespond(withSuccess(
                        "[{\"id\":30128,\"username\":\"11kkh19\",\"name\":\"김기호\",\"access_level\":40}]",
                        MediaType.APPLICATION_JSON
                ).headers(headers));

        GitLabPageResult<GitLabProjectDashboardClient.GitLabMemberRecord> result =
                client.members(ACCESS_TOKEN, PROJECT_ID, 1, 100);

        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(100);
        assertThat(result.totalElements()).isEqualTo(1L);
        assertThat(result.totalPages()).isEqualTo(1);
        assertThat(result.hasNext()).isFalse();
    }

    @Test
    @DisplayName("프로젝트 대시보드 client_언어 조회_언어 퍼센트 맵을 반환한다")
    void languages_success_returnsLanguageMap() {
        server.expect(requestTo(URI.create("https://lab.ssafy.com/api/v4/projects/502/languages")))
                .andRespond(withSuccess("{\"Java\":98.5,\"HTML\":1.5}", MediaType.APPLICATION_JSON));

        assertThat(client.languages(ACCESS_TOKEN, PROJECT_ID))
                .containsEntry("Java", 98.5)
                .containsEntry("HTML", 1.5);
    }

    @ParameterizedTest
    @CsvSource({
            "403,FORBIDDEN",
            "404,NOT_FOUND",
            "429,RATE_LIMITED",
            "500,UNAVAILABLE",
            "502,UNAVAILABLE"
    })
    @DisplayName("프로젝트 대시보드 client_HTTP 오류_안전한 GitLab dashboard 예외로 변환한다")
    void project_httpErrors_mapToDashboardApiException(int status, GitLabDashboardApiException.Reason expectedReason) {
        server.expect(requestTo(URI.create("https://lab.ssafy.com/api/v4/projects/502")))
                .andRespond(withStatus(HttpStatus.valueOf(status))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"provider-body-with-gitlab-at\"}"));

        assertThatThrownBy(() -> client.project(ACCESS_TOKEN, PROJECT_ID))
                .isInstanceOfSatisfying(GitLabDashboardApiException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(expectedReason));
    }

    @Test
    @DisplayName("프로젝트 대시보드 client_비정상 JSON_502 사유로 변환한다")
    void project_malformedJson_throwsInvalidResponse() {
        server.expect(requestTo(URI.create("https://lab.ssafy.com/api/v4/projects/502")))
                .andRespond(withSuccess("not-json", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.project(ACCESS_TOKEN, PROJECT_ID))
                .isInstanceOfSatisfying(GitLabDashboardApiException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(GitLabDashboardApiException.Reason.INVALID_RESPONSE));
    }

    @Test
    @DisplayName("프로젝트 대시보드 client_네트워크 실패_503 사유로 변환한다")
    void project_networkFailure_throwsUnavailable() {
        server.expect(requestTo(URI.create("https://lab.ssafy.com/api/v4/projects/502")))
                .andRespond(withException(new IOException("network unavailable")));

        assertThatThrownBy(() -> client.project(ACCESS_TOKEN, PROJECT_ID))
                .isInstanceOfSatisfying(GitLabDashboardApiException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(GitLabDashboardApiException.Reason.UNAVAILABLE));
    }
}
