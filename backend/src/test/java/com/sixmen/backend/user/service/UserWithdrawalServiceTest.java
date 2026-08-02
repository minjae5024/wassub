package com.sixmen.backend.user.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.auth.service.AuthService;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.workspace.exception.WorkspaceDeletionException;
import com.sixmen.backend.workspace.exception.WorkspaceDeletionException.Reason;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.service.WorkspaceDeletionService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class UserWithdrawalServiceTest {

    private static final Long USER_ID = 20L;
    private static final Long OWNED_WORKSPACE_ID = 10L;

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserToolAccountRepository accountRepository;
    @Mock
    private ExternalOAuthTokenRepository oauthTokenRepository;
    @Mock
    private WorkspaceMemberRepository memberRepository;
    @Mock
    private WorkspaceMemberCandidateRepository candidateRepository;
    @Mock
    private WorkspaceDeletionService deletionService;
    @Mock
    private StringRedisTemplate redis;

    @InjectMocks
    private UserWithdrawalService service;

    @Nested
    @DisplayName("OWNER 워크스페이스 보유 시")
    class WithOwnedWorkspace {

        @Test
        @DisplayName("OWNER인 워크스페이스가 남아 있으면 OWNED_WORKSPACE_EXISTS로 거부한다")
        void withdraw_ownsWorkspace_throwsOwnedWorkspaceExists() {
            when(deletionService.ownedWorkspaceIds(USER_ID)).thenReturn(List.of(OWNED_WORKSPACE_ID));

            assertThatThrownBy(() -> service.withdraw(USER_ID))
                    .isInstanceOf(WorkspaceDeletionException.class)
                    .extracting(e -> ((WorkspaceDeletionException) e).reason())
                    .isEqualTo(Reason.OWNED_WORKSPACE_EXISTS);
        }

        @Test
        @DisplayName("탈퇴가 거부되면 사용자를 삭제하지 않는다")
        void withdraw_ownsWorkspace_doesNotDeleteUser() {
            when(deletionService.ownedWorkspaceIds(USER_ID)).thenReturn(List.of(OWNED_WORKSPACE_ID));

            assertThatThrownBy(() -> service.withdraw(USER_ID))
                    .isInstanceOf(WorkspaceDeletionException.class);

            verify(userRepository, never()).deleteById(anyLong());
        }

        @Test
        @DisplayName("탈퇴가 거부되면 Refresh Token을 삭제하지 않는다")
        void withdraw_ownsWorkspace_keepsRefreshToken() {
            when(deletionService.ownedWorkspaceIds(USER_ID)).thenReturn(List.of(OWNED_WORKSPACE_ID));

            assertThatThrownBy(() -> service.withdraw(USER_ID))
                    .isInstanceOf(WorkspaceDeletionException.class);

            verify(redis, never()).delete(anyString());
        }
    }

    @Nested
    @DisplayName("MEMBER 권한만 보유 시")
    class WithoutOwnedWorkspace {

        @Test
        @DisplayName("멤버십과 도구 계정, OAuth 토큰, 사용자를 모두 삭제한다")
        void withdraw_memberOnly_deletesAllUserData() {
            givenNoOwnedWorkspace();

            service.withdraw(USER_ID);

            verify(memberRepository).deleteAllByUserId(USER_ID);
            verify(accountRepository).deleteAllByUserId(USER_ID);
            verify(oauthTokenRepository).deleteAllByUserId(USER_ID);
            verify(userRepository).deleteById(USER_ID);
        }

        @Test
        @DisplayName("Refresh Token을 Redis에서 삭제한다")
        void withdraw_memberOnly_deletesRefreshToken() {
            givenNoOwnedWorkspace();

            service.withdraw(USER_ID);

            verify(redis).delete(AuthService.REFRESH_KEY_PREFIX + USER_ID);
        }

        @Test
        @DisplayName("GitLab 식별자로 참여 후보를 삭제한다")
        void withdraw_hasGitLabAccount_deletesCandidateByProviderUserId() {
            when(deletionService.ownedWorkspaceIds(USER_ID)).thenReturn(List.of());
            when(accountRepository.findAllByUserId(USER_ID)).thenReturn(List.of(gitLabAccount("9001")));

            service.withdraw(USER_ID);

            verify(candidateRepository).deleteAllByProviderAndProviderUserId(ToolProvider.GITLAB, "9001");
        }

        @Test
        @DisplayName("도구 계정이 없으면 참여 후보 삭제를 호출하지 않는다")
        void withdraw_noToolAccount_skipsCandidateDeletion() {
            givenNoOwnedWorkspace();

            service.withdraw(USER_ID);

            verify(candidateRepository, never())
                    .deleteAllByProviderAndProviderUserId(any(ToolProvider.class), anyString());
        }
    }

    private void givenNoOwnedWorkspace() {
        when(deletionService.ownedWorkspaceIds(USER_ID)).thenReturn(List.of());
        when(accountRepository.findAllByUserId(USER_ID)).thenReturn(List.of());
    }

    private UserToolAccount gitLabAccount(String providerUserId) {
        User user = User.create("tester", "tester@ssafy.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        UserToolAccount account = UserToolAccount.create(user, ToolProvider.GITLAB, "lab.ssafy.com",
                providerUserId, "tester", "Tester", "tester@ssafy.com", null);
        ReflectionTestUtils.setField(account, "id", 1L);
        return account;
    }
}
