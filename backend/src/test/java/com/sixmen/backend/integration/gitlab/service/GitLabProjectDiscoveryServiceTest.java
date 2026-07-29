package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabAccess;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabNamespace;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabPermissions;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProject;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectMember;
import com.sixmen.backend.integration.gitlab.service.dto.ProjectCandidateResponse;
import com.sixmen.backend.integration.gitlab.service.dto.VerifiedGitLabProject;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GitLabProjectDiscoveryServiceTest {

    @Mock
    private GitLabApiClient client;

    @InjectMocks
    private GitLabProjectDiscoveryService service;

    @Test
    @DisplayName("추천 시 공식 신호로 점수화하고 최근 활동을 동점자 정렬 기준으로 사용한다")
    void recommend_scoresOfficialSignalsThenUsesRecentActivityAsTieBreaker() {
        GitLabProject official = project(502L, "S15P11A502", false,
                Instant.parse("2026-07-25T10:00:00Z"),
                new GitLabNamespace(44, "s15-webmobile1-sub1", "group"), 40);
        GitLabProject unofficial = project(501L, "my-miniproject", false,
                Instant.parse("2026-07-26T10:00:00Z"),
                new GitLabNamespace(10, "some-user", "user"), 40);
        when(client.findMaintainerProjects("token")).thenReturn(List.of(unofficial, official));

        List<ProjectCandidateResponse> result = service.recommend("token");

        assertThat(result).extracting(ProjectCandidateResponse::projectId).containsExactly(502L, 501L);
        assertThat(result).allSatisfy(candidate -> assertThat(candidate.selected()).isFalse());
    }

    @Test
    @DisplayName("점수가 같으면 최근 활동 시각이 늦은 프로젝트를 앞에 정렬한다")
    void recommend_usesLastActivityAsTieBreakerWhenScoresAreEqual() {
        GitLabProject older = project(1L, "not-official", false,
                Instant.parse("2026-07-20T10:00:00Z"),
                new GitLabNamespace(1, "team-a", "group"), 10);
        GitLabProject newer = project(2L, "not-official", false,
                Instant.parse("2026-07-25T10:00:00Z"),
                new GitLabNamespace(2, "team-b", "group"), 10);
        when(client.findMaintainerProjects("token")).thenReturn(List.of(older, newer));

        List<ProjectCandidateResponse> result = service.recommend("token");

        assertThat(result).extracting(ProjectCandidateResponse::projectId).containsExactly(2L, 1L);
    }

    @Test
    @DisplayName("보관된 프로젝트를 워크스페이스 생성용으로 재검증하면 예외를 던진다")
    void verify_rejectsArchivedOrNonMaintainerProject() {
        when(client.findProject("token", 502L)).thenReturn(project(502L, "S15P11A502", true,
                Instant.now(), new GitLabNamespace(44, "s15-webmobile1-sub1", "group"), 40));

        assertThatThrownBy(() -> service.verifyForWorkspaceCreate("token", 502L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Maintainer 미만 권한의 프로젝트를 재검증하면 예외를 던진다")
    void verify_rejectsWhenAccessLevelBelowMaintainer() {
        when(client.findProject("token", 502L)).thenReturn(project(502L, "S15P11A502", false,
                Instant.now(), new GitLabNamespace(44, "s15-webmobile1-sub1", "group"), 30));

        assertThatThrownBy(() -> service.verifyForWorkspaceCreate("token", 502L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("유효한 프로젝트를 재검증하면 멤버 목록을 포함해 반환한다")
    void verify_returnsProjectWithMembersWhenValid() {
        GitLabProject valid = project(502L, "S15P11A502", false,
                Instant.now(), new GitLabNamespace(44, "s15-webmobile1-sub1", "group"), 40);
        when(client.findProject("token", 502L)).thenReturn(valid);
        GitLabProjectMember member = new GitLabProjectMember(30128L, "11kkh19", "강기호", "https://avatar", 40);
        when(client.findProjectMembers("token", 502L)).thenReturn(List.of(member));

        VerifiedGitLabProject result = service.verifyForWorkspaceCreate("token", 502L);

        assertThat(result.projectId()).isEqualTo(502L);
        assertThat(result.projectName()).isEqualTo("S15P11A502");
        assertThat(result.namespaceId()).isEqualTo("44");
        assertThat(result.namespacePath()).isEqualTo("s15-webmobile1-sub1");
        assertThat(result.members()).containsExactly(member);
    }

    private GitLabProject project(long id, String name, boolean archived, Instant lastActivityAt,
                                  GitLabNamespace namespace, int accessLevel) {
        return new GitLabProject(id, name, archived, lastActivityAt, namespace,
                new GitLabPermissions(new GitLabAccess(accessLevel), null));
    }
}
