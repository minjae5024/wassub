package com.sixmen.backend.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectAccessToken;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectMember;
import com.sixmen.backend.integration.gitlab.exception.GitLabIntegrationException;
import com.sixmen.backend.integration.gitlab.service.GitLabProjectDiscoveryService;
import com.sixmen.backend.integration.gitlab.service.GitLabSetupAuthorizationService;
import com.sixmen.backend.integration.gitlab.service.dto.VerifiedGitLabProject;
import com.sixmen.backend.integration.gitlab.webhook.GitLabWebhookSetupService;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceMemberCandidate;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.dto.CreateWorkspaceRequest;
import com.sixmen.backend.workspace.dto.WorkspaceResponse;
import com.sixmen.backend.workspace.exception.WorkspaceAlreadyConnectedException;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class WorkspaceSetupServiceTest {

    private static final String INSTANCE_ID = "lab.ssafy.com";

    @Mock private GitLabSetupAuthorizationService ticketService;
    @Mock private GitLabProjectDiscoveryService discovery;
    @Mock private GitLabApiClient apiClient;
    @Mock private OAuthTokenCipher cipher;
    @Mock private WorkspaceRepository workspaceRepository;
    @Mock private WorkspaceMemberRepository memberRepository;
    @Mock private WorkspaceMemberCandidateRepository candidateRepository;
    @Mock private WorkspaceToolConnectionRepository connectionRepository;
    @Mock private UserRepository userRepository;
    @Mock private GitLabWebhookSetupService webhookSetupService;

    @InjectMocks
    private WorkspaceSetupService service;

    private User creator;

    @BeforeEach
    void setUp() {
        creator = User.create("강기호", "gihoo@example.com");
        ReflectionTestUtils.setField(creator, "id", 10L);
    }

    @Test
    @DisplayName("생성자를 OWNER로, GitLab 프로젝트 연결과 모든 GitLab 멤버를 후보로 저장한다")
    void create_createsWorkspaceOwnerConnectionAndAllGitLabCandidates() {
        when(connectionRepository.existsByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, INSTANCE_ID, "502")).thenReturn(false);
        when(ticketService.consumeAccessToken(10L, "ticket")).thenReturn("gitlab-at");
        when(userRepository.findById(10L)).thenReturn(java.util.Optional.of(creator));
        VerifiedGitLabProject project = verifiedProjectWithMembers(6);
        when(discovery.verifyForWorkspaceCreate("gitlab-at", 502L)).thenReturn(project);
        Workspace savedWorkspace = Workspace.create(project.projectName());
        ReflectionTestUtils.setField(savedWorkspace, "id", 1L);
        when(workspaceRepository.save(any(Workspace.class))).thenReturn(savedWorkspace);
        LocalDate expiresAt = LocalDate.now(ZoneOffset.UTC).plusDays(21);
        when(apiClient.createProjectAccessToken("gitlab-at", 502L, "wassub-dashboard",
                List.of("api", "self_rotate"), 40, expiresAt))
                .thenReturn(new GitLabProjectAccessToken(77L, "wassub-dashboard",
                        List.of("api", "self_rotate"), 40, expiresAt, "glpat-raw", true, false));
        when(cipher.encrypt("glpat-raw")).thenReturn("encrypted-pat");

        WorkspaceResponse result = service.create(10L, new CreateWorkspaceRequest(502L, "ticket"));

        assertThat(result.workspaceId()).isEqualTo(1L);
        assertThat(result.role()).isEqualTo("OWNER");
        verify(memberRepository).save(org.mockito.ArgumentMatchers.argThat(
                (WorkspaceMember m) -> m.getRole() == WorkspaceRole.OWNER));
        verify(connectionRepository).save(org.mockito.ArgumentMatchers.argThat(
                (WorkspaceToolConnection c) -> c.getAccessTokenId() == 77L
                        && "encrypted-pat".equals(c.getEncryptedAccessToken())
                        && c.getAccessTokenExpiresAt() != null));
        verify(candidateRepository).saveAll(org.mockito.ArgumentMatchers.argThat(
                (List<WorkspaceMemberCandidate> candidates) -> candidates.size() == 6));
    }

    @Test
    @DisplayName("PAT 발급이 실패하면 워크스페이스를 저장하지 않는다")
    void create_whenAccessTokenIssuanceFails_savesNothing() {
        when(connectionRepository.existsByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, INSTANCE_ID, "502")).thenReturn(false);
        when(ticketService.consumeAccessToken(10L, "ticket")).thenReturn("gitlab-at");
        when(userRepository.findById(10L)).thenReturn(java.util.Optional.of(creator));
        when(discovery.verifyForWorkspaceCreate("gitlab-at", 502L)).thenReturn(verifiedProjectWithMembers(1));
        when(apiClient.createProjectAccessToken(any(), org.mockito.ArgumentMatchers.anyLong(), any(),
                any(), org.mockito.ArgumentMatchers.anyInt(), any()))
                .thenThrow(new GitLabIntegrationException("PAT creation failed"));

        assertThatThrownBy(() -> service.create(10L, new CreateWorkspaceRequest(502L, "ticket")))
                .isInstanceOf(GitLabIntegrationException.class);

        verify(workspaceRepository, never()).save(any(Workspace.class));
        verify(connectionRepository, never()).save(any(WorkspaceToolConnection.class));
    }

    @Test
    @DisplayName("이미 연결된 GitLab 프로젝트면 ticket을 소비하지 않고 WorkspaceAlreadyConnectedException을 던진다")
    void create_whenProjectAlreadyConnected_throwsWithoutConsumingTicket() {
        when(connectionRepository.existsByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, INSTANCE_ID, "502")).thenReturn(true);

        assertThatThrownBy(() -> service.create(10L, new CreateWorkspaceRequest(502L, "ticket")))
                .isInstanceOf(WorkspaceAlreadyConnectedException.class);

        verify(ticketService, never()).consumeAccessToken(any(), any());
    }

    @Test
    @DisplayName("워크스페이스를 만들면 PAT로 훅 등록을 위임한다")
    void create_registersWebhookWithPat() {
        givenSuccessfulSetupStubs();

        service.create(10L, new CreateWorkspaceRequest(502L, "ticket"));

        verify(webhookSetupService).register(any(WorkspaceToolConnection.class), eq("glpat-raw"), eq(502L));
        verify(connectionRepository).save(any(WorkspaceToolConnection.class));
    }

    @Test
    @DisplayName("훅 등록이 실패해도 워크스페이스 생성은 성공한다")
    void create_survivesWebhookRegistrationFailure() {
        givenSuccessfulSetupStubs();
        when(webhookSetupService.register(any(WorkspaceToolConnection.class), anyString(), anyLong()))
                .thenThrow(new GitLabIntegrationException("GitLab rejected the webhook URL: x"));

        WorkspaceResponse response = service.create(10L, new CreateWorkspaceRequest(502L, "ticket"));

        assertThat(response.role()).isEqualTo("OWNER");
        verify(connectionRepository).save(any(WorkspaceToolConnection.class));
    }

    private void givenSuccessfulSetupStubs() {
        when(connectionRepository.existsByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, INSTANCE_ID, "502")).thenReturn(false);
        when(ticketService.consumeAccessToken(10L, "ticket")).thenReturn("gitlab-at");
        when(userRepository.findById(10L)).thenReturn(java.util.Optional.of(creator));
        VerifiedGitLabProject project = verifiedProjectWithMembers(1);
        when(discovery.verifyForWorkspaceCreate("gitlab-at", 502L)).thenReturn(project);
        Workspace savedWorkspace = Workspace.create(project.projectName());
        ReflectionTestUtils.setField(savedWorkspace, "id", 1L);
        when(workspaceRepository.save(any(Workspace.class))).thenReturn(savedWorkspace);
        LocalDate expiresAt = LocalDate.now(ZoneOffset.UTC).plusDays(21);
        when(apiClient.createProjectAccessToken("gitlab-at", 502L, "wassub-dashboard",
                List.of("api", "self_rotate"), 40, expiresAt))
                .thenReturn(new GitLabProjectAccessToken(77L, "wassub-dashboard",
                        List.of("api", "self_rotate"), 40, expiresAt, "glpat-raw", true, false));
        when(cipher.encrypt("glpat-raw")).thenReturn("encrypted-pat");
    }

    private VerifiedGitLabProject verifiedProjectWithMembers(int count) {
        List<GitLabProjectMember> members = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            members.add(new GitLabProjectMember(9000L + i, "user" + i, "User " + i,
                    "https://example.com/avatar" + i + ".png", 30));
        }
        return new VerifiedGitLabProject(502L, "S15P11A502", "44", "s15-webmobile1-sub1", members);
    }
}
