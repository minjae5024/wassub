package com.sixmen.backend.integration.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GitLabProjectSettingsClientTest {

    private MockRestServiceServer server;
    private GitLabProjectSettingsClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GitLabProjectSettingsClient(builder, "https://gitlab.example/api/v4");
    }

    @Test
    @DisplayName("프로젝트 설정 client_설정 조회_MR 설정 필드를 읽는다")
    void projectSettings_realResponseShape_readsMergeSettings() {
        // lab.ssafy.com 실측: 템플릿이 없으면 merge_requests_template 키가 응답에 오지 않는다.
        server.expect(requestTo("https://gitlab.example/api/v4/projects/502"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":502,"default_branch":"main","web_url":"https://gitlab.example/group/project",
                         "merge_method":"merge","squash_option":"default_on",
                         "remove_source_branch_after_merge":true,
                         "only_allow_merge_if_pipeline_succeeds":true,
                         "only_allow_merge_if_all_discussions_are_resolved":true}
                        """, MediaType.APPLICATION_JSON));

        GitLabProjectSettingsClient.GitLabProjectSettingsRecord result =
                client.projectSettings("project-pat", 502L);

        assertThat(result.mergeMethod()).isEqualTo("merge");
        assertThat(result.squashOption()).isEqualTo("default_on");
        assertThat(result.mergeRequestsTemplate()).isNull();
        assertThat(result.onlyAllowMergeIfAllDiscussionsAreResolved()).isTrue();
    }

    @Test
    @DisplayName("프로젝트 설정 client_boolean이 null_역직렬화에 실패하지 않는다")
    void projectSettings_nullBooleans_deserializesWithoutError() {
        server.expect(requestTo("https://gitlab.example/api/v4/projects/502"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":502,"default_branch":"main",
                         "remove_source_branch_after_merge":null,
                         "only_allow_merge_if_pipeline_succeeds":null,
                         "only_allow_merge_if_all_discussions_are_resolved":null}
                        """, MediaType.APPLICATION_JSON));

        GitLabProjectSettingsClient.GitLabProjectSettingsRecord result =
                client.projectSettings("project-pat", 502L);

        assertThat(result.removeSourceBranchAfterMerge()).isNull();
        assertThat(result.onlyAllowMergeIfPipelineSucceeds()).isNull();
    }

    @Test
    @DisplayName("프로젝트 설정 client_허용된 MR 설정만_PUT으로 전달한다")
    void updateProjectSettings_approvedSettings_sendsPutRequest() {
        GitLabProjectSettingsClient.GitLabProjectSettingsUpdate request =
                new GitLabProjectSettingsClient.GitLabProjectSettingsUpdate(
                        "merge", "default_on", "default", true, true, true);
        server.expect(requestTo("https://gitlab.example/api/v4/projects/502"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer project-pat"))
                .andExpect(content().json("""
                        {"merge_method":"merge","squash_option":"default_on",
                         "merge_requests_template":"default","remove_source_branch_after_merge":true,
                         "only_allow_merge_if_pipeline_succeeds":true,
                         "only_allow_merge_if_all_discussions_are_resolved":true}
                        """))
                .andRespond(withSuccess("""
                        {"id":502,"web_url":"https://gitlab.example/group/project","default_branch":"main",
                         "merge_method":"merge","squash_option":"default_on","merge_requests_template":"default",
                         "remove_source_branch_after_merge":true,"only_allow_merge_if_pipeline_succeeds":true,
                         "only_allow_merge_if_all_discussions_are_resolved":true}
                        """, MediaType.APPLICATION_JSON));

        client.updateProjectSettings("project-pat", 502L, request);

        server.verify();
    }

    @Test
    @DisplayName("프로젝트 설정 client_gitignore 생성_요청한 기본 브랜치에만 생성한다")
    void createFile_requestedDefaultBranch_sendsPostRequest() {
        server.expect(requestTo("https://gitlab.example/api/v4/projects/502/repository/files/.gitignore"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"branch\":\"main\",\"content\":\"*.class\",\"commit_message\":\"chore: add .gitignore\"}"))
                .andRespond(withSuccess("{\"file_path\":\".gitignore\"}", MediaType.APPLICATION_JSON));

        client.createFile("project-pat", 502L, ".gitignore", "main", "*.class", "chore: add .gitignore");

        server.verify();
    }
}
