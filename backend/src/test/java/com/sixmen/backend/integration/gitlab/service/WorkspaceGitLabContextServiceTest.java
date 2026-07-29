package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class WorkspaceGitLabContextServiceTest {

    private static final Long WORKSPACE_ID = 10L;
    private static final Long USER_ID = 20L;

    @Mock
    private WorkspaceRepository workspaceRepository;

    @Mock
    private WorkspaceMemberRepository memberRepository;

    @Mock
    private WorkspaceToolConnectionRepository connectionRepository;

    @Mock
    private OAuthTokenCipher cipher;

    @InjectMocks
    private WorkspaceGitLabContextService service;

    @Test
    @DisplayName("GitLab 대시보드 컨텍스트_워크스페이스 멤버_프로젝트 ID와 워크스페이스 PAT를 반환한다")
    void resolve_member_returnsProjectContext() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(true);
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(connectionWithProjectId("502")));
        when(cipher.decrypt("encrypted-pat")).thenReturn("gitlab-pat");

        assertThat(service.resolve(USER_ID, WORKSPACE_ID))
                .isEqualTo(new WorkspaceGitLabContext(502L, "gitlab-pat"));
    }

    @Test
    @DisplayName("GitLab 대시보드 컨텍스트_PAT 만료_409 사유로 거절한다")
    void resolve_expiredAccessToken_throwsAccessTokenExpired() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(true);
        WorkspaceToolConnection expired = connectionWithProjectId("502");
        ReflectionTestUtils.setField(expired, "accessTokenExpiresAt", Instant.now().minusSeconds(60));
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.resolve(USER_ID, WORKSPACE_ID))
                .isInstanceOfSatisfying(GitLabDashboardAccessException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(
                                GitLabDashboardAccessException.Reason.ACCESS_TOKEN_EXPIRED));
        verify(cipher, never()).decrypt("encrypted-pat");
    }

    @Test
    @DisplayName("GitLab 대시보드 컨텍스트_PAT 미발급_409 사유로 거절한다")
    void resolve_missingAccessToken_throwsGitLabNotConnected() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(true);
        WorkspaceToolConnection withoutToken = connectionWithProjectId("502");
        ReflectionTestUtils.setField(withoutToken, "encryptedAccessToken", null);
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(withoutToken));

        assertThatThrownBy(() -> service.resolve(USER_ID, WORKSPACE_ID))
                .isInstanceOfSatisfying(GitLabDashboardAccessException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(
                                GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED));
    }

    @Test
    @DisplayName("GitLab 대시보드 컨텍스트_워크스페이스 없음_404 사유로 거절한다")
    void resolve_workspaceMissing_throwsWorkspaceNotFound() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resolve(USER_ID, WORKSPACE_ID))
                .isInstanceOfSatisfying(GitLabDashboardAccessException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(
                                GitLabDashboardAccessException.Reason.WORKSPACE_NOT_FOUND));
    }

    @Test
    @DisplayName("GitLab 대시보드 컨텍스트_미참여 사용자_토큰 조회 없이 403 사유로 거절한다")
    void resolve_nonMember_throwsNotMemberWithoutTokenLookup() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.resolve(USER_ID, WORKSPACE_ID))
                .isInstanceOfSatisfying(GitLabDashboardAccessException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(
                                GitLabDashboardAccessException.Reason.NOT_MEMBER));
        verify(connectionRepository, never()).findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB);
    }

    @Test
    @DisplayName("GitLab 대시보드 컨텍스트_GitLab 연결 없음_409 사유로 거절한다")
    void resolve_connectionMissing_throwsGitLabNotConnected() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(true);
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resolve(USER_ID, WORKSPACE_ID))
                .isInstanceOfSatisfying(GitLabDashboardAccessException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(
                                GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED));
    }

    @Test
    @DisplayName("GitLab 대시보드 컨텍스트_토큰 복호화 실패_409 사유로 변환한다")
    void resolve_tokenUnavailable_throwsReauthRequired() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(true);
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(connectionWithProjectId("502")));
        when(cipher.decrypt("encrypted-pat")).thenThrow(new IllegalStateException("decrypt failed"));

        assertThatThrownBy(() -> service.resolve(USER_ID, WORKSPACE_ID))
                .isInstanceOfSatisfying(GitLabDashboardAccessException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(
                                GitLabDashboardAccessException.Reason.REAUTH_REQUIRED));
    }

    @Test
    @DisplayName("GitLab OWNER 컨텍스트_MEMBER 권한_토큰 조회 전에 거절한다")
    void resolveOwner_nonOwner_throwsNotOwnerBeforeReturningToken() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.findByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID))
                .thenReturn(Optional.of(member(WorkspaceRole.MEMBER)));

        assertThatThrownBy(() -> service.resolveOwner(USER_ID, WORKSPACE_ID))
                .isInstanceOfSatisfying(GitLabDashboardAccessException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(
                                GitLabDashboardAccessException.Reason.NOT_OWNER));
        verify(connectionRepository, never()).findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB);
    }

    private Workspace workspace() {
        Workspace workspace = Workspace.create("dashboard-team");
        ReflectionTestUtils.setField(workspace, "id", WORKSPACE_ID);
        return workspace;
    }

    private WorkspaceToolConnection connectionWithProjectId(String projectId) {
        Workspace workspace = workspace();
        WorkspaceToolConnection connection = WorkspaceToolConnection.gitLab(
                workspace,
                "lab.ssafy.com",
                Long.parseLong(projectId),
                "44",
                "s15-webmobile1-sub1",
                "S15P11A502",
                7L,
                "encrypted-pat",
                Instant.now().plus(Duration.ofDays(21))
        );
        ReflectionTestUtils.setField(connection, "id", 99L);
        return connection;
    }

    private WorkspaceMember member(WorkspaceRole role) {
        User user = User.create("member", "member@example.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return role == WorkspaceRole.OWNER
                ? WorkspaceMember.owner(workspace(), user)
                : WorkspaceMember.member(workspace(), user);
    }
}
