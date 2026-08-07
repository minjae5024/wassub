package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectAccessToken;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenResponse;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenRotateResponse;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class GitLabAccessTokenServiceTest {

    private static final Long WORKSPACE_ID = 10L;
    private static final Long USER_ID = 20L;
    private static final long PROJECT_ID = 502L;

    @Mock
    private GitLabApiClient apiClient;

    @Mock
    private OAuthTokenCipher cipher;

    @Mock
    private WorkspaceRepository workspaceRepository;

    @Mock
    private WorkspaceMemberRepository memberRepository;

    @Mock
    private WorkspaceToolConnectionRepository connectionRepository;

    @InjectMocks
    private GitLabAccessTokenService service;

    // ── getStatus ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("PAT 상태 조회_워크스페이스 멤버_토큰 원문 없이 메타데이터만 반환한다")
    void getStatus_member_returnsMetadataOnly() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(true);
        Instant expiresAt = Instant.now().plus(Duration.ofDays(21));
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(connection(7L, "encrypted-pat", expiresAt)));

        GitLabAccessTokenResponse result = service.getStatus(USER_ID, WORKSPACE_ID);

        assertThat(result).isEqualTo(new GitLabAccessTokenResponse(7L, expiresAt, true));
        verify(cipher, never()).decrypt(anyString());
    }

    @Test
    @DisplayName("PAT 상태 조회_만료된 토큰_active=false로 반환한다")
    void getStatus_expiredToken_returnsInactive() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(true);
        Instant expiredAt = Instant.now().minusSeconds(60);
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(connection(7L, "encrypted-pat", expiredAt)));

        assertThat(service.getStatus(USER_ID, WORKSPACE_ID).active()).isFalse();
    }

    @Test
    @DisplayName("PAT 상태 조회_미참여 사용자_커넥션 조회 없이 403 사유로 거절한다")
    void getStatus_nonMember_throwsNotMember() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(false);

        assertReason(() -> service.getStatus(USER_ID, WORKSPACE_ID),
                GitLabDashboardAccessException.Reason.NOT_MEMBER);
        verify(connectionRepository, never()).findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB);
    }

    @Test
    @DisplayName("PAT 상태 조회_워크스페이스 없음_404 사유로 거절한다")
    void getStatus_workspaceMissing_throwsWorkspaceNotFound() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.empty());

        assertReason(() -> service.getStatus(USER_ID, WORKSPACE_ID),
                GitLabDashboardAccessException.Reason.WORKSPACE_NOT_FOUND);
    }

    @Test
    @DisplayName("PAT 상태 조회_PAT 미발급 커넥션_409 사유로 거절한다")
    void getStatus_connectionWithoutToken_throwsGitLabNotConnected() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(true);
        WorkspaceToolConnection withoutToken = connection(null, null, null);
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(withoutToken));

        assertReason(() -> service.getStatus(USER_ID, WORKSPACE_ID),
                GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED);
    }

    // ── rotate ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("PAT rotate_OWNER_기존 PAT로 self/rotate를 호출하고 새 토큰을 암호화해 저장한다")
    void rotate_owner_rotatesWithCurrentTokenAndPersistsEncrypted() {
        Workspace workspace = workspace();
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace));
        when(memberRepository.findByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID))
                .thenReturn(Optional.of(WorkspaceMember.owner(workspace, user())));
        WorkspaceToolConnection connection =
                connection(7L, "encrypted-old-pat", Instant.now().plus(Duration.ofDays(3)));
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(connection));
        when(cipher.decrypt("encrypted-old-pat")).thenReturn("old-pat");
        LocalDate rotatedExpiry = LocalDate.now(ZoneOffset.UTC)
                .plusDays(GitLabAccessTokenService.TOKEN_VALIDITY_DAYS);
        when(apiClient.rotateProjectAccessToken("old-pat", PROJECT_ID, rotatedExpiry))
                .thenReturn(projectAccessToken(8L, "new-pat", rotatedExpiry));
        when(cipher.encrypt("new-pat")).thenReturn("encrypted-new-pat");

        GitLabAccessTokenRotateResponse result = service.rotate(USER_ID, WORKSPACE_ID);

        Instant expectedExpiresAt = rotatedExpiry.atStartOfDay(ZoneOffset.UTC).toInstant();
        assertThat(result).isEqualTo(new GitLabAccessTokenRotateResponse(8L, expectedExpiresAt, true));
        assertThat(connection.getAccessTokenId()).isEqualTo(8L);
        assertThat(connection.getEncryptedAccessToken()).isEqualTo("encrypted-new-pat");
        assertThat(connection.getAccessTokenExpiresAt()).isEqualTo(expectedExpiresAt);
        verify(connectionRepository).save(connection);
    }

    @Test
    @DisplayName("PAT rotate_MEMBER_GitLab 호출 없이 403 사유로 거절한다")
    void rotate_member_throwsNotOwnerWithoutGitLabCall() {
        Workspace workspace = workspace();
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace));
        when(memberRepository.findByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID))
                .thenReturn(Optional.of(WorkspaceMember.member(workspace, user())));

        assertReason(() -> service.rotate(USER_ID, WORKSPACE_ID),
                GitLabDashboardAccessException.Reason.NOT_OWNER);
        verify(apiClient, never()).rotateProjectAccessToken(anyString(), anyLong(), any());
        verify(connectionRepository, never()).save(any());
    }

    @Test
    @DisplayName("PAT rotate_미참여 사용자_403 사유로 거절한다")
    void rotate_nonMember_throwsNotMember() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace()));
        when(memberRepository.findByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(Optional.empty());

        assertReason(() -> service.rotate(USER_ID, WORKSPACE_ID),
                GitLabDashboardAccessException.Reason.NOT_MEMBER);
        verify(apiClient, never()).rotateProjectAccessToken(anyString(), anyLong(), any());
    }

    @Test
    @DisplayName("PAT rotate_PAT 미발급 커넥션_409 사유로 거절한다")
    void rotate_connectionWithoutToken_throwsGitLabNotConnected() {
        Workspace workspace = workspace();
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace));
        when(memberRepository.findByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID))
                .thenReturn(Optional.of(WorkspaceMember.owner(workspace, user())));
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(connection(null, null, null)));

        assertReason(() -> service.rotate(USER_ID, WORKSPACE_ID),
                GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED);
        verify(apiClient, never()).rotateProjectAccessToken(anyString(), anyLong(), any());
    }

    /**
     * 만료된 PAT로도 rotate를 시도한다는 사실을 고정한다.
     * rotate는 회전 대상 토큰 자신으로 인증하므로 만료 후에는 GitLab이 거절하며,
     * 서비스가 사전에 막지 않는다는 것이 현재 동작이다(ADR-0007의 복구 불가 제약).
     */
    @Test
    @DisplayName("PAT rotate_만료된 PAT_사전 차단 없이 GitLab 호출까지 진행한다")
    void rotate_expiredToken_stillCallsGitLab() {
        Workspace workspace = workspace();
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(workspace));
        when(memberRepository.findByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID))
                .thenReturn(Optional.of(WorkspaceMember.owner(workspace, user())));
        when(connectionRepository.findByWorkspaceIdAndProvider(WORKSPACE_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(connection(7L, "encrypted-expired-pat", Instant.now().minusSeconds(60))));
        when(cipher.decrypt("encrypted-expired-pat")).thenReturn("expired-pat");
        LocalDate rotatedExpiry = LocalDate.now(ZoneOffset.UTC)
                .plusDays(GitLabAccessTokenService.TOKEN_VALIDITY_DAYS);
        when(apiClient.rotateProjectAccessToken("expired-pat", PROJECT_ID, rotatedExpiry))
                .thenReturn(projectAccessToken(8L, "new-pat", rotatedExpiry));
        when(cipher.encrypt("new-pat")).thenReturn("encrypted-new-pat");

        assertThat(service.rotate(USER_ID, WORKSPACE_ID).rotated()).isTrue();
        verify(apiClient).rotateProjectAccessToken("expired-pat", PROJECT_ID, rotatedExpiry);
    }

    // ── fixtures ───────────────────────────────────────────────────────────

    private void assertReason(Runnable call, GitLabDashboardAccessException.Reason expected) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(GitLabDashboardAccessException.class, exception ->
                        assertThat(exception.reason()).isEqualTo(expected));
    }

    private Workspace workspace() {
        Workspace workspace = Workspace.create("dashboard-team");
        ReflectionTestUtils.setField(workspace, "id", WORKSPACE_ID);
        return workspace;
    }

    private User user() {
        User user = User.create("강기호", "gihoo@example.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }

    private WorkspaceToolConnection connection(Long accessTokenId, String encryptedToken, Instant expiresAt) {
        WorkspaceToolConnection connection = WorkspaceToolConnection.gitLab(
                workspace(),
                "lab.ssafy.com",
                PROJECT_ID,
                "44",
                "s15-webmobile1-sub1",
                "S15P11A502",
                accessTokenId,
                encryptedToken,
                expiresAt
        );
        ReflectionTestUtils.setField(connection, "id", 99L);
        return connection;
    }

    private GitLabProjectAccessToken projectAccessToken(long id, String token, LocalDate expiresAt) {
        return new GitLabProjectAccessToken(id, "wassub-dashboard", List.of("api", "self_rotate"),
                40, expiresAt, token, true, false);
    }
}
