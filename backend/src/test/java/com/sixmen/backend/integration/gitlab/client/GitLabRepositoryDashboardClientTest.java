package com.sixmen.backend.integration.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GitLabRepositoryDashboardClientTest {

    private static final String ACCESS_TOKEN = "gitlab-at";

    private MockRestServiceServer server;
    private GitLabRepositoryDashboardClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GitLabRepositoryDashboardClient(builder, "https://lab.ssafy.com/api/v4");
    }

    @Test
    @DisplayName("저장소 대시보드 client_커밋 목록_선택 필터만 포함한 URL로 요청한다")
    void commits_requestContract_sendsSelectedFiltersOnly() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/repository/commits?ref_name=main&with_stats=true&page=1&per_page=20")))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
                .andRespond(withSuccess("[{\"id\":\"abc\",\"short_id\":\"abc\",\"title\":\"feat\"}]", MediaType.APPLICATION_JSON));

        GitLabPageResult<GitLabRepositoryDashboardClient.GitLabCommitRecord> result = client.commits(
                ACCESS_TOKEN,
                502L,
                "main",
                null,
                null,
                null,
                null,
                true,
                1,
                20
        );

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).sha()).isEqualTo("abc");
    }

    @Test
    @DisplayName("저장소 대시보드 client_커밋 diff_파일 변경 목록을 요청한다")
    void diff_requestContract_returnsFileChanges() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/repository/commits/abc/diff")))
                .andRespond(withSuccess(
                        "[{\"old_path\":\"A.java\",\"new_path\":\"A.java\",\"new_file\":false,\"renamed_file\":false,\"deleted_file\":false,\"diff\":\"+x\"}]",
                        MediaType.APPLICATION_JSON
                ));

        assertThat(client.diff(ACCESS_TOKEN, 502L, "abc")).hasSize(1);
    }

    @Test
    @DisplayName("저장소 대시보드 client_브랜치 목록_페이지 헤더와 함께 반환한다")
    void branches_pageHeaders_returnsPageMetadata() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Page", "1");
        headers.add("X-Per-Page", "20");
        headers.add("X-Next-Page", "2");

        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/repository/branches?search=main&page=1&per_page=20")))
                .andRespond(withSuccess(
                        "[{\"name\":\"main\",\"default\":true,\"protected\":true,\"merged\":false,\"developers_can_push\":true,\"developers_can_merge\":true,\"can_push\":true,\"web_url\":\"https://lab.ssafy.com/branch\",\"commit\":{\"id\":\"abc\",\"short_id\":\"abc\",\"title\":\"feat\",\"author_name\":\"kim\",\"created_at\":\"2026-07-25T10:00:00Z\"}}]",
                        MediaType.APPLICATION_JSON
                ).headers(headers));

        GitLabPageResult<GitLabRepositoryDashboardClient.GitLabBranchRecord> result =
                client.branches(ACCESS_TOKEN, 502L, "main", null, null, 1, 20);

        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(20);
        assertThat(result.hasNext()).isTrue();
    }

    @Test
    @DisplayName("저장소 대시보드 client_보호 브랜치의 boolean이 null_역직렬화에 실패하지 않는다")
    void protectedBranches_nullBooleans_deserializesWithoutError() {
        // lab.ssafy.com(CE)은 Premium 기능인 code_owner_approval_required를 null로 보낸다.
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/protected_branches")))
                .andRespond(withSuccess("""
                        [{"name":"develop",
                          "push_access_levels":[{"access_level":40,"access_level_description":"Maintainers"}],
                          "merge_access_levels":[{"access_level":40,"access_level_description":"Maintainers"}],
                          "allow_force_push":false,
                          "code_owner_approval_required":null,
                          "inherited":null}]
                        """, MediaType.APPLICATION_JSON));

        List<GitLabRepositoryDashboardClient.GitLabProtectedBranchRecord> result =
                client.protectedBranches(ACCESS_TOKEN, 502L, null);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).name()).isEqualTo("develop");
        assertThat(result.get(0).codeOwnerApprovalRequired()).isNull();
        assertThat(result.get(0).inherited()).isNull();
        assertThat(result.get(0).pushAccessLevels()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({
            "403,FORBIDDEN",
            "404,NOT_FOUND",
            "429,RATE_LIMITED",
            "500,UNAVAILABLE"
    })
    @DisplayName("저장소 대시보드 client_HTTP 오류_안전한 GitLab dashboard 예외로 변환한다")
    void commitDetail_httpErrors_mapToDashboardApiException(int status, GitLabDashboardApiException.Reason expected) {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/repository/commits/abc")))
                .andRespond(withStatus(HttpStatus.valueOf(status))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"provider-body-with-gitlab-at\"}"));

        assertThatThrownBy(() -> client.commitDetail(ACCESS_TOKEN, 502L, "abc"))
                .isInstanceOfSatisfying(GitLabDashboardApiException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(expected));
    }

    @Test
    @DisplayName("저장소 대시보드 client_비정상 JSON_502 사유로 변환한다")
    void commitDetail_malformedJson_throwsInvalidResponse() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/repository/commits/abc")))
                .andRespond(withSuccess("not-json", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.commitDetail(ACCESS_TOKEN, 502L, "abc"))
                .isInstanceOfSatisfying(GitLabDashboardApiException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(GitLabDashboardApiException.Reason.INVALID_RESPONSE));
    }

    @Test
    @DisplayName("저장소 대시보드 client_네트워크 실패_503 사유로 변환한다")
    void commitDetail_networkFailure_throwsUnavailable() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/repository/commits/abc")))
                .andRespond(withException(new IOException("network unavailable")));

        assertThatThrownBy(() -> client.commitDetail(ACCESS_TOKEN, 502L, "abc"))
                .isInstanceOfSatisfying(GitLabDashboardApiException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(GitLabDashboardApiException.Reason.UNAVAILABLE));
    }
}
