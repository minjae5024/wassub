package com.sixmen.backend.integration.gitlab;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProject;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectMember;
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
}
