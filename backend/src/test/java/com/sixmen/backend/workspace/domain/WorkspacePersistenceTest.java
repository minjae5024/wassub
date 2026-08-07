package com.sixmen.backend.workspace.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

/**
 * workspace 도메인 신규 테이블의 unique 제약이 실제 DB 레벨에서 지켜지는지 검증한다.
 *
 * <p>제약 위반을 실제로 관측해야 하므로 {@code @Transactional}을 붙이지 않는다. 따라서 각 테스트가
 * 커밋한 행이 다음 테스트에도 남는다 — 새 테스트를 추가할 때 externalProjectId와 providerUserId는
 * 다른 테스트가 쓰지 않은 값을 써야 한다.
 */
@SpringBootTest
@ActiveProfiles("test")
class WorkspacePersistenceTest {

    private static final String INSTANCE_ID = "lab.ssafy.com";

    @Autowired private WorkspaceRepository workspaceRepository;
    @Autowired private WorkspaceMemberRepository workspaceMemberRepository;
    @Autowired private WorkspaceMemberCandidateRepository candidateRepository;
    @Autowired private WorkspaceToolConnectionRepository connectionRepository;

    @Test
    void sameGitLabProjectCannotBeConnectedToTwoWorkspaces_expectedDataIntegrityViolationException() {
        Workspace firstWorkspace = workspaceRepository.saveAndFlush(Workspace.create("first"));
        Workspace secondWorkspace = workspaceRepository.saveAndFlush(Workspace.create("second"));

        connectionRepository.save(connection(firstWorkspace, "502"));

        assertThatThrownBy(() -> connectionRepository.saveAndFlush(connection(secondWorkspace, "502")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sameGitLabUserCannotBeCandidateTwiceInSameWorkspace_expectedDataIntegrityViolationException() {
        Workspace workspace = workspaceRepository.saveAndFlush(Workspace.create("team"));

        candidateRepository.save(candidate(workspace, "9001"));

        assertThatThrownBy(() -> candidateRepository.saveAndFlush(candidate(workspace, "9001")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void create_gitLabConnection_convertsNumericProjectIdToString() {
        Workspace workspace = workspaceRepository.saveAndFlush(Workspace.create("team"));

        WorkspaceToolConnection saved = connectionRepository.saveAndFlush(connection(workspace, "777"));

        assertThat(saved.getExternalProjectId()).isEqualTo("777");
    }

    @Test
    @DisplayName("GitLab webhook 상태_연결 저장 후_모든 필드가 영속된다")
    void configureGitLabWebhook_persistedConnection_persistsFields() {
        Workspace workspace = workspaceRepository.saveAndFlush(Workspace.create("team"));
        WorkspaceToolConnection connection = connectionRepository.saveAndFlush(connection(workspace, "778"));

        connection.configureGitLabWebhook(91L, "https://funnel.example", "ciphertext");
        WorkspaceToolConnection reloaded = connectionRepository.saveAndFlush(connection);

        assertThat(reloaded.getGitlabWebhookId()).isEqualTo(91L);
        assertThat(reloaded.getGitlabWebhookCallbackBaseUrl()).isEqualTo("https://funnel.example");
        assertThat(reloaded.getEncryptedGitlabWebhookSecret()).isEqualTo("ciphertext");
    }

    private WorkspaceToolConnection connection(Workspace workspace, String projectId) {
        return WorkspaceToolConnection.gitLab(
                workspace, INSTANCE_ID, Long.parseLong(projectId), "10", "team/namespace", "project-name",
                7L, "encrypted-pat", java.time.Instant.parse("2026-08-17T00:00:00Z"));
    }

    private WorkspaceMemberCandidate candidate(Workspace workspace, String providerUserId) {
        return WorkspaceMemberCandidate.create(
                workspace, ToolProvider.GITLAB, INSTANCE_ID, providerUserId,
                "gihoo", "Gihoo Kang", "https://example.com/avatar.png", 30);
    }
}
