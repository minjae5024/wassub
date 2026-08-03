package com.sixmen.backend.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.exception.GitLabIntegrationException;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.exception.WorkspaceDeletionException;
import com.sixmen.backend.workspace.exception.WorkspaceDeletionException.Reason;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class WorkspaceDeletionServiceTest {

    private static final Long WORKSPACE_ID = 10L;
    private static final Long USER_ID = 20L;
    private static final long PROJECT_ID = 1373907L;
    private static final long TOKEN_ID = 4242L;
    private static final long HOOK_ID = 777L;

    @Mock
    private WorkspaceRepository workspaceRepository;
    @Mock
    private WorkspaceMemberRepository memberRepository;
    @Mock
    private WorkspaceToolConnectionRepository connectionRepository;
    @Mock
    private WorkspaceDataEraser dataEraser;
    @Mock
    private GitLabApiClient gitLabApiClient;
    @Mock
    private OAuthTokenCipher cipher;
    @Spy
    private List<WorkspaceResourceCleaner> cleaners = new ArrayList<>();

    @InjectMocks
    private WorkspaceDeletionService service;

    @Nested
    @DisplayName("권한 검증")
    class Authorization {

        @Test
        @DisplayName("워크스페이스가 없으면 WORKSPACE_NOT_FOUND로 거부한다")
        void delete_workspaceMissing_throwsWorkspaceNotFound() {
            when(workspaceRepository.existsById(WORKSPACE_ID)).thenReturn(false);

            assertThatThrownBy(() -> service.delete(USER_ID, WORKSPACE_ID))
                    .isInstanceOf(WorkspaceDeletionException.class)
                    .extracting(e -> ((WorkspaceDeletionException) e).reason())
                    .isEqualTo(Reason.WORKSPACE_NOT_FOUND);
        }

        @Test
        @DisplayName("멤버가 아니면 NOT_OWNER로 거부한다")
        void delete_notMember_throwsNotOwner() {
            when(workspaceRepository.existsById(WORKSPACE_ID)).thenReturn(true);
            when(memberRepository.findByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.delete(USER_ID, WORKSPACE_ID))
                    .isInstanceOf(WorkspaceDeletionException.class)
                    .extracting(e -> ((WorkspaceDeletionException) e).reason())
                    .isEqualTo(Reason.NOT_OWNER);
        }

        @Test
        @DisplayName("MEMBER 권한이면 NOT_OWNER로 거부한다")
        void delete_memberRole_throwsNotOwner() {
            when(workspaceRepository.existsById(WORKSPACE_ID)).thenReturn(true);
            when(memberRepository.findByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID))
                    .thenReturn(Optional.of(member(false)));

            assertThatThrownBy(() -> service.delete(USER_ID, WORKSPACE_ID))
                    .isInstanceOf(WorkspaceDeletionException.class)
                    .extracting(e -> ((WorkspaceDeletionException) e).reason())
                    .isEqualTo(Reason.NOT_OWNER);
        }

        @Test
        @DisplayName("권한 검증에 실패하면 DB 삭제를 수행하지 않는다")
        void delete_notOwner_doesNotEraseData() {
            when(workspaceRepository.existsById(WORKSPACE_ID)).thenReturn(true);
            when(memberRepository.findByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID))
                    .thenReturn(Optional.of(member(false)));

            assertThatThrownBy(() -> service.delete(USER_ID, WORKSPACE_ID))
                    .isInstanceOf(WorkspaceDeletionException.class);

            verify(dataEraser, never()).erase(anyLong());
        }
    }

    @Nested
    @DisplayName("GitLab 자원 정리")
    class GitLabCleanup {

        @Test
        @DisplayName("OWNER가 삭제하면 웹훅과 PAT를 회수한 뒤 데이터를 지운다")
        void delete_ownerWithWebhook_revokesHookAndTokenThenErases() {
            givenOwner();
            givenConnection(HOOK_ID);

            service.delete(USER_ID, WORKSPACE_ID);

            verify(gitLabApiClient).deleteProjectHook("pat", PROJECT_ID, HOOK_ID);
            verify(gitLabApiClient).revokeProjectAccessToken("pat", PROJECT_ID, TOKEN_ID);
            verify(dataEraser).erase(WORKSPACE_ID);
        }

        @Test
        @DisplayName("PAT 회수는 웹훅 삭제 이후에 수행한다")
        void delete_ownerWithWebhook_deletesHookBeforeRevokingToken() {
            givenOwner();
            givenConnection(HOOK_ID);

            service.delete(USER_ID, WORKSPACE_ID);

            InOrder order = inOrder(gitLabApiClient);
            order.verify(gitLabApiClient).deleteProjectHook("pat", PROJECT_ID, HOOK_ID);
            order.verify(gitLabApiClient).revokeProjectAccessToken("pat", PROJECT_ID, TOKEN_ID);
        }

        @Test
        @DisplayName("등록된 웹훅이 없으면 웹훅 삭제를 호출하지 않는다")
        void delete_noWebhookRegistered_skipsHookDeletion() {
            givenOwner();
            givenConnection(null);

            service.delete(USER_ID, WORKSPACE_ID);

            verify(gitLabApiClient, never()).deleteProjectHook(anyString(), anyLong(), anyLong());
            verify(gitLabApiClient).revokeProjectAccessToken("pat", PROJECT_ID, TOKEN_ID);
        }

        @Test
        @DisplayName("GitLab 정리가 실패하면 GITLAB_CLEANUP_FAILED로 중단한다")
        void delete_gitLabRevokeFails_throwsCleanupFailed() {
            givenOwner();
            givenConnection(null);
            doThrow(new GitLabIntegrationException("revoke failed"))
                    .when(gitLabApiClient).revokeProjectAccessToken(anyString(), anyLong(), anyLong());

            assertThatThrownBy(() -> service.delete(USER_ID, WORKSPACE_ID))
                    .isInstanceOf(WorkspaceDeletionException.class)
                    .extracting(e -> ((WorkspaceDeletionException) e).reason())
                    .isEqualTo(Reason.GITLAB_CLEANUP_FAILED);
        }

        @Test
        @DisplayName("GitLab 정리가 실패하면 DB를 삭제하지 않는다")
        void delete_gitLabRevokeFails_doesNotEraseData() {
            givenOwner();
            givenConnection(null);
            doThrow(new GitLabIntegrationException("revoke failed"))
                    .when(gitLabApiClient).revokeProjectAccessToken(anyString(), anyLong(), anyLong());

            assertThatThrownBy(() -> service.delete(USER_ID, WORKSPACE_ID))
                    .isInstanceOf(WorkspaceDeletionException.class);

            verify(dataEraser, never()).erase(anyLong());
        }

        @Test
        @DisplayName("연동 정보가 없으면 GitLab 호출 없이 데이터만 지운다")
        void delete_noConnection_erasesWithoutGitLabCall() {
            givenOwner();
            when(connectionRepository.findAllByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of());

            service.delete(USER_ID, WORKSPACE_ID);

            verify(gitLabApiClient, never()).revokeProjectAccessToken(anyString(), anyLong(), anyLong());
            verify(dataEraser).erase(WORKSPACE_ID);
        }

        @Test
        @DisplayName("암호화된 PAT가 없는 연동 정보는 GitLab 정리를 건너뛴다")
        void delete_connectionWithoutToken_skipsGitLabCall() {
            givenOwner();
            WorkspaceToolConnection connection = WorkspaceToolConnection.gitLab(
                    workspace(), "lab.ssafy.com", PROJECT_ID, "1396257", "s15-webmobile1-sub1",
                    "S15P11A502", TOKEN_ID, null, Instant.now().plusSeconds(3600));
            when(connectionRepository.findAllByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of(connection));

            service.delete(USER_ID, WORKSPACE_ID);

            verify(gitLabApiClient, never()).revokeProjectAccessToken(anyString(), anyLong(), anyLong());
            verify(dataEraser).erase(WORKSPACE_ID);
        }
    }

    @Nested
    @DisplayName("OWNER 워크스페이스 조회")
    class OwnedWorkspaces {

        @Test
        @DisplayName("OWNER인 워크스페이스 ID만 반환한다")
        void ownedWorkspaceIds_mixedRoles_returnsOnlyOwnerWorkspaces() {
            when(memberRepository.findAllByUserId(USER_ID))
                    .thenReturn(List.of(member(true), member(false)));

            assertThat(service.ownedWorkspaceIds(USER_ID)).containsExactly(WORKSPACE_ID);
        }

        @Test
        @DisplayName("OWNER인 워크스페이스가 없으면 빈 목록을 반환한다")
        void ownedWorkspaceIds_onlyMemberRoles_returnsEmpty() {
            when(memberRepository.findAllByUserId(USER_ID)).thenReturn(List.of(member(false)));

            assertThat(service.ownedWorkspaceIds(USER_ID)).isEmpty();
        }
    }

    private void givenOwner() {
        when(workspaceRepository.existsById(WORKSPACE_ID)).thenReturn(true);
        when(memberRepository.findByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID))
                .thenReturn(Optional.of(member(true)));
    }

    private void givenConnection(Long hookId) {
        WorkspaceToolConnection connection = WorkspaceToolConnection.gitLab(
                workspace(), "lab.ssafy.com", PROJECT_ID, "1396257", "s15-webmobile1-sub1",
                "S15P11A502", TOKEN_ID, "encrypted-pat", Instant.now().plusSeconds(3600));
        if (hookId != null) {
            connection.configureGitLabWebhook(hookId, "https://callback.example.com", "encrypted-secret");
        }
        when(connectionRepository.findAllByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of(connection));
        when(cipher.decrypt("encrypted-pat")).thenReturn("pat");
    }

    private Workspace workspace() {
        Workspace workspace = Workspace.create("S15P11A502");
        ReflectionTestUtils.setField(workspace, "id", WORKSPACE_ID);
        return workspace;
    }

    private WorkspaceMember member(boolean owner) {
        User user = User.create("tester", "tester@ssafy.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        WorkspaceMember member = owner
                ? WorkspaceMember.owner(workspace(), user)
                : WorkspaceMember.member(workspace(), user);
        ReflectionTestUtils.setField(member, "id", 1L);
        return member;
    }
}
