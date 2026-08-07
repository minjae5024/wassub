package com.sixmen.backend.integration.gitlab;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProject;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectMember;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectHook;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GitLabApiClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("프로젝트 응답 역직렬화 시 project_access와 namespace를 매핑한다")
    void projectResponse_mapsProjectAccessAndNamespace() throws Exception {
        GitLabProject p = objectMapper.readValue("""
                {"id":502,"name":"S15P11A502","archived":false,
                 "last_activity_at":"2026-07-25T10:00:00Z",
                 "namespace":{"id":44,"full_path":"s15-webmobile1-sub1","kind":"group"},
                 "permissions":{"project_access":{"access_level":40},"group_access":null}}
                """, GitLabProject.class);

        assertThat(p.id()).isEqualTo(502L);
        assertThat(p.projectAccessLevel()).isEqualTo(40);
        assertThat(p.namespace().kind()).isEqualTo("group");
    }

    @Test
    @DisplayName("project_access가 없으면 group_access로 프로젝트 접근 수준을 매핑한다")
    void projectResponse_mapsGroupAccessWhenProjectAccessIsAbsent() throws Exception {
        GitLabProject p = objectMapper.readValue("""
                {"id":501,"name":"other-project","archived":false,
                 "last_activity_at":"2026-07-20T10:00:00Z",
                 "namespace":{"id":10,"full_path":"some-user","kind":"user"},
                 "permissions":{"project_access":null,"group_access":{"access_level":30}}}
                """, GitLabProject.class);

        assertThat(p.projectAccessLevel()).isEqualTo(30);
    }

    @Test
    @DisplayName("멤버 응답 역직렬화 시 id, username, name, avatar, access_level을 매핑한다")
    void memberResponse_mapsIdUsernameNameAvatarAccessLevel() throws Exception {
        GitLabProjectMember member = objectMapper.readValue("""
                {"id":30128,"username":"11kkh19","name":"강기호",
                 "avatar_url":"https://avatar","access_level":40}
                """, GitLabProjectMember.class);

        assertThat(member.id()).isEqualTo(30128L);
        assertThat(member.username()).isEqualTo("11kkh19");
        assertThat(member.name()).isEqualTo("강기호");
        assertThat(member.avatarUrl()).isEqualTo("https://avatar");
        assertThat(member.accessLevel()).isEqualTo(40);
    }

    @Test
    @DisplayName("훅 생성 요청은 name, description, merge_requests/note를 켜고 push를 명시적으로 끈다")
    void createProjectHookRequest_enablesMrAndNote_disablesPush() throws Exception {
        String json = objectMapper.writeValueAsString(
                new GitLabApiClient.CreateProjectHookRequest(
                        "Wassub Dashboard Webhook", "Wassub AI 코드 리뷰 및 MR 알림 수신용 웹훅",
                        "https://hooks.example.test/api/gitlab/webhooks", "s3cret", true, true, false, true));

        assertThat(json).contains("\"name\":\"Wassub Dashboard Webhook\"");
        assertThat(json).contains("\"description\":\"Wassub AI 코드 리뷰 및 MR 알림 수신용 웹훅\"");
        assertThat(json).contains("\"merge_requests_events\":true");
        assertThat(json).contains("\"note_events\":true");
        assertThat(json).contains("\"push_events\":false");
        assertThat(json).contains("\"enable_ssl_verification\":true");
        assertThat(json).contains("\"token\":\"s3cret\"");
    }

    @Test
    @DisplayName("훅 응답 역직렬화 시 모르는 필드를 무시하고 id와 이벤트 플래그를 매핑한다")
    void projectHookResponse_mapsIdAndEventFlags() throws Exception {
        GitLabProjectHook hook = objectMapper.readValue("""
                {"id":881,"url":"https://hooks.example.test/api/gitlab/webhooks",
                 "merge_requests_events":true,"note_events":true,"push_events":false,
                 "token_present":true,"alert_status":"executable","url_variables":[],
                 "created_at":"2026-08-03T12:00:00Z"}
                """, GitLabProjectHook.class);

        assertThat(hook.id()).isEqualTo(881L);
        assertThat(hook.mergeRequestsEvents()).isTrue();
        assertThat(hook.noteEvents()).isTrue();
        assertThat(hook.pushEvents()).isFalse();
        assertThat(hook.tokenPresent()).isTrue();
    }
}
