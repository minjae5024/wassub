package com.sixmen.backend.integration.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GitLabMergeRequestDashboardClientTest {

    private MockRestServiceServer server;
    private GitLabMergeRequestDashboardClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GitLabMergeRequestDashboardClient(builder, "https://lab.ssafy.com/api/v4");
    }

    @Test
    @DisplayName("MR 대시보드 client_MR 목록_프로젝트 로컬 iid 기준 API를 호출한다")
    void list_requestContract_returnsPagedMergeRequests() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/merge_requests?state=opened&page=1&per_page=20")))
                .andRespond(withSuccess("[{\"id\":102,\"iid\":15,\"title\":\"Login\",\"state\":\"opened\"}]",
                        MediaType.APPLICATION_JSON));

        GitLabPageResult<GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord> result = client.list(
                "gitlab-at", 502L, "opened", null, null, null, 1, 20
        );

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).iid()).isEqualTo(15L);
    }

    @Test
    @DisplayName("MR 대시보드 client_상세와 changes_전역 ID가 아닌 iid 경로를 사용한다")
    void detailAndChanges_useProjectLocalIidPath() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/merge_requests/15")))
                .andRespond(withSuccess("{\"id\":102,\"iid\":15,\"title\":\"Login\",\"state\":\"opened\"}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/merge_requests/15/changes")))
                .andRespond(withSuccess(
                        "{\"id\":102,\"iid\":15,\"changes\":[{\"old_path\":\"A.java\",\"new_path\":\"A.java\",\"diff\":\"+x\"}]}",
                        MediaType.APPLICATION_JSON
                ));

        assertThat(client.detail("gitlab-at", 502L, 15L).iid()).isEqualTo(15L);
        assertThat(client.changes("gitlab-at", 502L, 15L).changes()).hasSize(1);
    }

    @Test
    @DisplayName("MR 대시보드 client_목록 응답_상세와 동일한 snake_case 필드를 읽는다")
    void list_widenedFields_deserializesSnakeCaseProperties() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/merge_requests?state=opened&page=1&per_page=20")))
                .andRespond(withSuccess("""
                        [{"id":102,"iid":15,"title":"Login","state":"opened",
                          "web_url":"https://lab.ssafy.com/mr/15",
                          "merge_status":"cannot_be_merged",
                          "source_branch":"feature/login","target_branch":"develop",
                          "assignees":[{"id":30129,"username":"assignee"}],
                          "reviewers":[{"id":30130,"username":"reviewer"}],
                          "draft":false,"user_notes_count":7,
                          "created_at":"2026-07-25T10:00:00Z","updated_at":"2026-07-25T11:00:00Z",
                          "detailed_merge_status":"conflict",
                          "has_conflicts":true,
                          "sha":"8271b6322db4bda9c7268a779ca7a1451d7274bf"}]
                        """, MediaType.APPLICATION_JSON));

        GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord record = client.list(
                "gitlab-at", 502L, "opened", null, null, null, 1, 20
        ).content().get(0);

        assertThat(record.mergeStatus()).isEqualTo("cannot_be_merged");
        assertThat(record.sourceBranch()).isEqualTo("feature/login");
        assertThat(record.targetBranch()).isEqualTo("develop");
        assertThat(record.assignees()).hasSize(1);
        assertThat(record.reviewers()).hasSize(1);
        assertThat(record.draft()).isFalse();
        assertThat(record.userNotesCount()).isEqualTo(7);
        assertThat(record.createdAt()).isEqualTo(Instant.parse("2026-07-25T10:00:00Z"));
        assertThat(record.updatedAt()).isEqualTo(Instant.parse("2026-07-25T11:00:00Z"));
        assertThat(record.detailedMergeStatus()).isEqualTo("conflict");
        assertThat(record.hasConflicts()).isTrue();
        assertThat(record.sha()).isEqualTo("8271b6322db4bda9c7268a779ca7a1451d7274bf");
    }

    @Test
    @DisplayName("MR 대시보드 client_discussions_iid 경로와 per_page를 붙여 호출한다")
    void discussions_requestContract_deserializesNotes() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/merge_requests/53/discussions"
                                + "?page=1&per_page=100")))
                .andRespond(withSuccess("""
                        [{"id":"e32bffab","individual_note":true,"resolvable":false,
                          "notes":[{"id":2683474,"body":"requested review from @minjae5024",
                            "system":true,
                            "author":{"id":29958,"username":"dutjddnr0916","name":"여성욱",
                              "avatar_url":"https://lab.ssafy.com/avatar/29958.png"},
                            "created_at":"2026-07-27T16:55:51.031+09:00",
                            "updated_at":"2026-07-27T16:55:51.035+09:00"}]},
                         {"id":"49ab6498","individual_note":true,"resolvable":false,
                          "notes":[{"id":2686001,"body":"현재 로직은 DB 트랜잭션 안에서...",
                            "system":false,
                            "author":{"id":30145,"username":"minjae5024","name":"이민재",
                              "avatar_url":"https://secure.gravatar.com/avatar/5e83c0"},
                            "created_at":"2026-07-28T14:08:52.611+09:00",
                            "updated_at":"2026-07-28T14:08:52.611+09:00"}]}]
                        """, MediaType.APPLICATION_JSON));

        GitLabPageResult<GitLabMergeRequestDashboardClient.GitLabDiscussionRecord> result =
                client.discussions("gitlab-at", 502L, 53L, 1, 100);

        assertThat(result.content()).hasSize(2);

        GitLabMergeRequestDashboardClient.GitLabNoteRecord systemNote =
                result.content().get(0).notes().get(0);
        assertThat(systemNote.noteId()).isEqualTo(2683474L);
        assertThat(systemNote.system()).isTrue();

        GitLabMergeRequestDashboardClient.GitLabNoteRecord humanNote =
                result.content().get(1).notes().get(0);
        assertThat(humanNote.noteId()).isEqualTo(2686001L);
        assertThat(humanNote.system()).isFalse();
        assertThat(humanNote.body()).startsWith("현재 로직은");
        assertThat(humanNote.author().name()).isEqualTo("이민재");
        assertThat(humanNote.author().avatarUrl()).isEqualTo("https://secure.gravatar.com/avatar/5e83c0");
        assertThat(humanNote.createdAt()).isEqualTo(Instant.parse("2026-07-28T05:08:52.611Z"));
        assertThat(humanNote.updatedAt()).isEqualTo(Instant.parse("2026-07-28T05:08:52.611Z"));
    }

    @ParameterizedTest
    @CsvSource({
            "403,FORBIDDEN",
            "404,NOT_FOUND",
            "429,RATE_LIMITED",
            "500,UNAVAILABLE"
    })
    @DisplayName("MR 대시보드 client_HTTP 오류_안전한 GitLab dashboard 예외로 변환한다")
    void detail_httpErrors_mapToDashboardApiException(int status, GitLabDashboardApiException.Reason expected) {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/merge_requests/15")))
                .andRespond(withStatus(HttpStatus.valueOf(status))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"provider-body-with-gitlab-at\"}"));

        assertThatThrownBy(() -> client.detail("gitlab-at", 502L, 15L))
                .isInstanceOfSatisfying(GitLabDashboardApiException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(expected));
    }

    @Test
    @DisplayName("MR 대시보드 client_네트워크 실패_503 사유로 변환한다")
    void detail_networkFailure_throwsUnavailable() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/502/merge_requests/15")))
                .andRespond(withException(new IOException("network unavailable")));

        assertThatThrownBy(() -> client.detail("gitlab-at", 502L, 15L))
                .isInstanceOfSatisfying(GitLabDashboardApiException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(GitLabDashboardApiException.Reason.UNAVAILABLE));
    }
}
