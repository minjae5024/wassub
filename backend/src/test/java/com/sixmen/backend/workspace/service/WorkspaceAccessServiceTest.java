package com.sixmen.backend.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceMemberCandidate;
import com.sixmen.backend.workspace.dto.WorkspaceAccessResponse;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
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
class WorkspaceAccessServiceTest {

    private static final String INSTANCE_ID = "lab.ssafy.com";
    private static final Long USER_ID = 20L;

    @Mock private WorkspaceRepository workspaceRepository;
    @Mock private WorkspaceMemberRepository memberRepository;
    @Mock private WorkspaceMemberCandidateRepository candidateRepository;
    @Mock private UserToolAccountRepository accountRepository;

    @InjectMocks
    private WorkspaceAccessService service;

    @Test
    @DisplayName("실제 참여 중인 워크스페이스가 있으면 JOINED와 목록을 반환한다")
    void access_whenUserHasMemberships_returnsJoined() {
        Workspace workspace = Workspace.create("active-team");
        ReflectionTestUtils.setField(workspace, "id", 1L);
        User user = User.create("강기호", "gihoo@example.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        WorkspaceMember member = WorkspaceMember.owner(workspace, user);
        when(memberRepository.findAllByUserId(USER_ID)).thenReturn(List.of(member));
        when(workspaceRepository.findAllById(List.of(1L))).thenReturn(List.of(workspace));

        WorkspaceAccessResponse result = service.getAccess(USER_ID);

        assertThat(result.status()).isEqualTo("JOINED");
        assertThat(result.workspaces()).hasSize(1);
        assertThat(result.workspaces().get(0).role()).isEqualTo("OWNER");
        assertThat(result.workspaces().get(0).readonly()).isFalse();
    }

    @Test
    @DisplayName("종료된 워크스페이스의 참여 이력은 readonly=true로 포함한다")
    void access_whenMembershipWorkspaceEnded_returnsReadonlyTrue() {
        Workspace endedWorkspace = Workspace.create("past-team");
        ReflectionTestUtils.setField(endedWorkspace, "id", 2L);
        endedWorkspace.end();
        User user = User.create("강기호", "gihoo@example.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        WorkspaceMember member = WorkspaceMember.owner(endedWorkspace, user);
        when(memberRepository.findAllByUserId(USER_ID)).thenReturn(List.of(member));
        when(workspaceRepository.findAllById(List.of(2L))).thenReturn(List.of(endedWorkspace));

        WorkspaceAccessResponse result = service.getAccess(USER_ID);

        assertThat(result.status()).isEqualTo("JOINED");
        assertThat(result.workspaces().get(0).readonly()).isTrue();
    }

    @Test
    @DisplayName("참여 이력이 없고 GitLab 계정과 일치하는 후보가 있으면 JOIN_AVAILABLE을 반환한다")
    void access_whenCandidateMatchesGitLabAccount_returnsJoinAvailable() {
        when(memberRepository.findAllByUserId(USER_ID)).thenReturn(List.of());
        when(accountRepository.findByUserIdAndProviderAndInstanceId(USER_ID, ToolProvider.GITLAB, INSTANCE_ID))
                .thenReturn(Optional.of(accountWithExternalId("30128")));
        Workspace workspace = Workspace.create("candidate-team");
        ReflectionTestUtils.setField(workspace, "id", 3L);
        WorkspaceMemberCandidate candidate = WorkspaceMemberCandidate.create(workspace, ToolProvider.GITLAB,
                INSTANCE_ID, "30128", "gihoo", "Gihoo Kang", "https://example.com/avatar.png", 40);
        when(candidateRepository.findAllByProviderAndInstanceIdAndProviderUserId(
                ToolProvider.GITLAB, INSTANCE_ID, "30128")).thenReturn(List.of(candidate));
        when(workspaceRepository.findAllById(List.of(3L))).thenReturn(List.of(workspace));

        WorkspaceAccessResponse result = service.getAccess(USER_ID);

        assertThat(result.status()).isEqualTo("JOIN_AVAILABLE");
        assertThat(result.workspaces()).hasSize(1);
        assertThat(result.workspaces().get(0).workspaceId()).isEqualTo(3L);
    }

    /**
     * 로그인한 사용자가 워크스페이스도 후보도 없을 때 실제로 받는 상태다.
     *
     * <p>주의: 이 상태는 "소유자가 연동할 때까지 기다려라"를 뜻하지만, 아래
     * {@link #access_whenNoGitLabAccount_returnsNoGitLabProject()}의 설명대로
     * {@code NO_GITLAB_PROJECT}가 도달 불가이므로 <b>Maintainer 권한이 있어 직접 워크스페이스를
     * 만들 수 있는 사용자도 이 상태를 받는다.</b> 두 상황을 가르려면 사용자의 Maintainer 프로젝트
     * 목록이 필요한데 이 서비스에는 GitLab 토큰이 없다(ADR-0005).
     */
    @Test
    @DisplayName("GitLab 계정은 있으나 일치하는 후보가 없으면 PROJECT_OWNER_CONNECTION_PENDING을 반환한다")
    void access_whenGitLabAccountHasNoCandidateWorkspace_returnsOwnerConnectionPending() {
        when(memberRepository.findAllByUserId(USER_ID)).thenReturn(List.of());
        when(accountRepository.findByUserIdAndProviderAndInstanceId(USER_ID, ToolProvider.GITLAB, INSTANCE_ID))
                .thenReturn(Optional.of(accountWithExternalId("30128")));
        when(candidateRepository.findAllByProviderAndInstanceIdAndProviderUserId(
                ToolProvider.GITLAB, INSTANCE_ID, "30128")).thenReturn(List.of());

        WorkspaceAccessResponse result = service.getAccess(USER_ID);

        assertThat(result.status()).isEqualTo("PROJECT_OWNER_CONNECTION_PENDING");
        assertThat(result.workspaces()).isEmpty();
    }

    /**
     * 분기 자체는 이렇게 동작하지만, <b>이 전제는 운영에서 성립하지 않는다.</b>
     *
     * <p>{@code GitLabUserAccountService.findOrCreate}가 로그인마다
     * {@code user_tool_accounts} 행을 보장하므로(createNew 또는 refreshExisting),
     * 로그인을 마친 사용자에게 {@code accountRepository}가 빈 값을 돌려주는 일은 없다.
     * 즉 {@code NO_GITLAB_PROJECT}는 <b>도달 불가</b>이고, 이 테스트가 통과하는 것은
     * Mockito가 그 상태를 인위적으로 만들어 주기 때문이다.
     *
     * <p>판정 로직을 고칠 때 "네 상태가 모두 커버됨"으로 읽지 말 것. 실제로 쓰이는 상태는
     * JOINED / JOIN_AVAILABLE / PROJECT_OWNER_CONNECTION_PENDING 세 개다.
     */
    @Test
    @DisplayName("GitLab 계정이 없으면 NO_GITLAB_PROJECT를 반환한다 (운영에서는 도달 불가)")
    void access_whenNoGitLabAccount_returnsNoGitLabProject() {
        when(memberRepository.findAllByUserId(USER_ID)).thenReturn(List.of());
        when(accountRepository.findByUserIdAndProviderAndInstanceId(USER_ID, ToolProvider.GITLAB, INSTANCE_ID))
                .thenReturn(Optional.empty());

        WorkspaceAccessResponse result = service.getAccess(USER_ID);

        assertThat(result.status()).isEqualTo("NO_GITLAB_PROJECT");
        assertThat(result.workspaces()).isEmpty();
    }

    private UserToolAccount accountWithExternalId(String providerUserId) {
        User user = User.create("강기호", "gihoo@example.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return UserToolAccount.create(user, ToolProvider.GITLAB, INSTANCE_ID, providerUserId,
                "gihoo", "Gihoo Kang", "gihoo@example.com", "https://example.com/avatar.png");
    }
}
