package com.sixmen.backend.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.dto.JoinWorkspaceResponse;
import com.sixmen.backend.workspace.exception.WorkspaceMembershipException;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class WorkspaceMembershipServiceTest {

    private static final String INSTANCE_ID = "lab.ssafy.com";
    private static final Long WORKSPACE_ID = 3L;
    private static final Long USER_ID = 20L;

    @Mock private WorkspaceRepository workspaceRepository;
    @Mock private WorkspaceMemberRepository memberRepository;
    @Mock private WorkspaceMemberCandidateRepository candidateRepository;
    @Mock private UserToolAccountRepository accountRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks
    private WorkspaceMembershipService service;

    private Workspace activeWorkspace;
    private User user;

    @BeforeEach
    void setUp() {
        activeWorkspace = Workspace.create("team");
        ReflectionTestUtils.setField(activeWorkspace, "id", WORKSPACE_ID);
        user = User.create("팀원", "member@example.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
    }

    @Test
    @DisplayName("내 GitLab ID가 후보와 일치하면 MEMBER로 참여시킨다")
    void join_matchesCurrentUsersGitLabIdToCandidateAndCreatesMember() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(activeWorkspace));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(false);
        when(accountRepository.findByUserIdAndProviderAndInstanceId(USER_ID, ToolProvider.GITLAB, INSTANCE_ID))
                .thenReturn(Optional.of(accountWithExternalId("30128")));
        when(candidateRepository.existsByWorkspaceIdAndProviderAndProviderUserId(
                WORKSPACE_ID, ToolProvider.GITLAB, "30128")).thenReturn(true);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(memberRepository.save(any(WorkspaceMember.class))).thenAnswer(invocation -> invocation.getArgument(0));

        JoinWorkspaceResponse result = service.join(USER_ID, WORKSPACE_ID);

        assertThat(result.workspaceId()).isEqualTo(WORKSPACE_ID);
        assertThat(result.role()).isEqualTo("MEMBER");
        org.mockito.Mockito.verify(memberRepository).save(org.mockito.ArgumentMatchers.argThat(
                (WorkspaceMember member) -> member.getRole() == WorkspaceRole.MEMBER));
    }

    @Test
    @DisplayName("GitLab 계정이 연동되어 있지 않으면 참여 후보가 아니므로 403 예외를 던진다")
    void join_withoutGitLabAccount_throwsNotCandidate() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(activeWorkspace));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(false);
        when(accountRepository.findByUserIdAndProviderAndInstanceId(USER_ID, ToolProvider.GITLAB, INSTANCE_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.join(USER_ID, WORKSPACE_ID))
                .isInstanceOf(WorkspaceMembershipException.class)
                .satisfies(e -> assertThat(((WorkspaceMembershipException) e).reason())
                        .isEqualTo(WorkspaceMembershipException.Reason.NOT_CANDIDATE));
    }

    @Test
    @DisplayName("GitLab 계정은 있지만 후보 목록에 없으면 403 예외를 던진다")
    void join_gitLabAccountNotInCandidateList_throwsNotCandidate() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(activeWorkspace));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(false);
        when(accountRepository.findByUserIdAndProviderAndInstanceId(USER_ID, ToolProvider.GITLAB, INSTANCE_ID))
                .thenReturn(Optional.of(accountWithExternalId("99999")));
        when(candidateRepository.existsByWorkspaceIdAndProviderAndProviderUserId(
                WORKSPACE_ID, ToolProvider.GITLAB, "99999")).thenReturn(false);

        assertThatThrownBy(() -> service.join(USER_ID, WORKSPACE_ID))
                .isInstanceOf(WorkspaceMembershipException.class)
                .satisfies(e -> assertThat(((WorkspaceMembershipException) e).reason())
                        .isEqualTo(WorkspaceMembershipException.Reason.NOT_CANDIDATE));
    }

    @Test
    @DisplayName("이미 참여한 워크스페이스면 409 예외를 던진다")
    void join_alreadyMember_throwsAlreadyMember() {
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(activeWorkspace));
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.join(USER_ID, WORKSPACE_ID))
                .isInstanceOf(WorkspaceMembershipException.class)
                .satisfies(e -> assertThat(((WorkspaceMembershipException) e).reason())
                        .isEqualTo(WorkspaceMembershipException.Reason.ALREADY_MEMBER));
    }

    @Test
    @DisplayName("존재하지 않는 워크스페이스면 IllegalArgumentException을 던진다")
    void join_workspaceNotFound_throwsIllegalArgument() {
        when(workspaceRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.join(USER_ID, 999L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("종료된 워크스페이스는 참여할 수 없어 409 예외를 던진다")
    void join_endedWorkspace_throwsWorkspaceEnded() {
        activeWorkspace.end();
        when(workspaceRepository.findById(WORKSPACE_ID)).thenReturn(Optional.of(activeWorkspace));

        assertThatThrownBy(() -> service.join(USER_ID, WORKSPACE_ID))
                .isInstanceOf(WorkspaceMembershipException.class)
                .satisfies(e -> assertThat(((WorkspaceMembershipException) e).reason())
                        .isEqualTo(WorkspaceMembershipException.Reason.WORKSPACE_ENDED));
    }

    private UserToolAccount accountWithExternalId(String providerUserId) {
        return UserToolAccount.create(user, ToolProvider.GITLAB, INSTANCE_ID, providerUserId,
                "gihoo", "Gihoo Kang", "gihoo@example.com", "https://example.com/avatar.png");
    }
}
