package com.sixmen.backend.user.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.mattermost.pairing.repository.MattermostPairingCodeRepository;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.integration.notion.page.repository.NotionPageFavoriteRepository;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class UserDataEraserTest {

    private static final Long USER_ID = 20L;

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
    private NotionPageFavoriteRepository favoriteRepository;
    @Mock
    private MattermostPairingCodeRepository pairingCodeRepository;

    @InjectMocks
    private UserDataEraser eraser;

    @Test
    @DisplayName("멤버십과 도구 계정, OAuth 토큰, 사용자를 모두 삭제한다")
    void erase_deletesAllUserData() {
        when(accountRepository.findAllByUserId(USER_ID)).thenReturn(List.of());

        eraser.erase(USER_ID);

        var order = inOrder(favoriteRepository, memberRepository, userRepository);
        order.verify(favoriteRepository).deleteAllByUserId(USER_ID);
        order.verify(memberRepository).deleteAllByUserId(USER_ID);
        order.verify(userRepository).deleteById(USER_ID);
        verify(accountRepository).deleteAllByUserId(USER_ID);
        verify(oauthTokenRepository).deleteAllByUserId(USER_ID);
    }

    @Test
    @DisplayName("GitLab 식별자로 참여 후보를 삭제한다")
    void erase_hasGitLabAccount_deletesCandidateByProviderUserId() {
        when(accountRepository.findAllByUserId(USER_ID)).thenReturn(List.of(gitLabAccount("9001")));

        eraser.erase(USER_ID);

        verify(candidateRepository).deleteAllByProviderAndProviderUserId(ToolProvider.GITLAB, "9001");
    }

    @Test
    @DisplayName("도구 계정이 없으면 참여 후보 삭제를 호출하지 않는다")
    void erase_noToolAccount_skipsCandidateDeletion() {
        when(accountRepository.findAllByUserId(USER_ID)).thenReturn(List.of());

        eraser.erase(USER_ID);

        verify(candidateRepository, never())
                .deleteAllByProviderAndProviderUserId(any(ToolProvider.class), anyString());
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
