package com.sixmen.backend.integration.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import java.net.URI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GitLabMergeRequestNoteClientTest {

    private MockRestServiceServer server;
    private GitLabMergeRequestDashboardClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GitLabMergeRequestDashboardClient(builder, "https://lab.ssafy.com/api/v4");
    }

    @Test
    @DisplayName("createNote_MR에 리뷰 작성_Notes API를 POST로 호출한다")
    void createNote_publishesReview_callsNotesApi() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/1373907/merge_requests/112/notes")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.body").value("## AI 리뷰"))
                .andRespond(withSuccess("{\"id\":921,\"body\":\"## AI 리뷰\"}", MediaType.APPLICATION_JSON));

        var note = client.createNote("gitlab-at", 1373907L, 112L, "## AI 리뷰");

        assertThat(note.noteId()).isEqualTo(921L);
        server.verify();
    }

    @Test
    @DisplayName("createNote_GitLab 5xx_UNAVAILABLE 예외를 던진다")
    void createNote_serverError_throwsUnavailable() {
        // Why: 이 예외가 GlobalExceptionHandler에서 503이 되고, FastAPI가 그걸 보고 재시도한다.
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/1373907/merge_requests/112/notes")))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.createNote("gitlab-at", 1373907L, 112L, "## AI 리뷰"))
                .isInstanceOf(GitLabDashboardApiException.class)
                .hasFieldOrPropertyWithValue("reason", GitLabDashboardApiException.Reason.UNAVAILABLE);
    }

    @Test
    @DisplayName("notes_기존 note 목록 조회_marker 검사에 쓸 본문을 돌려준다")
    void notes_listExisting_returnsBodiesForMarkerCheck() {
        server.expect(requestTo(URI.create(
                        "https://lab.ssafy.com/api/v4/projects/1373907/merge_requests/112/notes?per_page=100")))
                .andRespond(withSuccess(
                        "[{\"id\":900,\"body\":\"사람 코멘트\"},"
                                + "{\"id\":921,\"body\":\"## AI 리뷰\\n<!-- ssagy-ai-review:job-1 -->\"}]",
                        MediaType.APPLICATION_JSON));

        var notes = client.notes("gitlab-at", 1373907L, 112L);

        assertThat(notes).hasSize(2);
        assertThat(notes.get(1).body()).contains("ssagy-ai-review:job-1");
    }
}
