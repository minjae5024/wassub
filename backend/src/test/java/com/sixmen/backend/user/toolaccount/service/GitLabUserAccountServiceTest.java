package com.sixmen.backend.user.toolaccount.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabUser;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class GitLabUserAccountServiceTest {

    @Mock private UserToolAccountRepository accountRepository;
    @Mock private GitLabUserAccountWriter writer;
    @InjectMocks private GitLabUserAccountService service;

    private User existingUser;

    @BeforeEach
    void setUp() {
        existingUser = User.create("강기호", "11kkh19@naver.com");
        ReflectionTestUtils.setField(existingUser, "id", 1L);
    }

    @Test
    void findOrCreate_existingGitLabId_returnsItsUserAndRefreshesSnapshot() {
        UserToolAccount existing = account(existingUser, "30128", "old-name");
        when(accountRepository.findByProviderAndInstanceIdAndProviderUserId(
                ToolProvider.GITLAB, "lab.ssafy.com", "30128")).thenReturn(Optional.of(existing));
        when(writer.refreshExisting("30128", gitLabUser(30128L, "new-name"))).thenReturn(existingUser);

        User result = service.findOrCreate(gitLabUser(30128L, "new-name"));

        assertThat(result).isSameAs(existingUser);
        verify(writer).refreshExisting("30128", gitLabUser(30128L, "new-name"));
        verify(writer, never()).createNew(any());
    }

    @Test
    void findOrCreate_newGitLabId_delegatesCreationToNewTransactionWriter() {
        when(accountRepository.findByProviderAndInstanceIdAndProviderUserId(any(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(writer.createNew(gitLabUser(30128L, "강기호"))).thenReturn(existingUser);

        assertThat(service.findOrCreate(gitLabUser(30128L, "강기호"))).isSameAs(existingUser);

        verify(writer).createNew(gitLabUser(30128L, "강기호"));
        verify(writer, never()).refreshExisting(anyString(), any());
    }

    @Test
    void findOrCreate_whenWriterHasUniqueConflict_loadsTheWinningAccountAfterRollback() {
        when(accountRepository.findByProviderAndInstanceIdAndProviderUserId(any(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        doThrow(new DataIntegrityViolationException("uk_tool_account_external"))
                .when(writer).createNew(any());
        when(writer.refreshExisting("30128", gitLabUser(30128L, "강기호"))).thenReturn(existingUser);

        assertThat(service.findOrCreate(gitLabUser(30128L, "강기호"))).isSameAs(existingUser);
    }

    private GitLabUser gitLabUser(long id, String name) {
        return new GitLabUser(id, "11kkh19", name, "11kkh19@naver.com", "https://avatar");
    }

    private UserToolAccount account(User user, String providerUserId, String username) {
        return UserToolAccount.create(
                user, ToolProvider.GITLAB, "lab.ssafy.com", providerUserId,
                username, username, "old@example.com", "https://old-avatar");
    }
}
