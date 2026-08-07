package com.sixmen.backend.user.toolaccount.service;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabUser;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GitLabUserAccountService {

    private final UserToolAccountRepository accountRepository;
    private final GitLabUserAccountWriter writer;

    public User findOrCreate(GitLabUser gitLabUser) {
        String providerUserId = Long.toString(gitLabUser.id());
        Optional<UserToolAccount> existing = accountRepository.findByProviderAndInstanceIdAndProviderUserId(
                ToolProvider.GITLAB, GitLabUserAccountWriter.INSTANCE_ID, providerUserId);

        if (existing.isPresent()) {
            return writer.refreshExisting(providerUserId, gitLabUser);
        }

        try {
            return writer.createNew(gitLabUser);
        } catch (DataIntegrityViolationException e) {
            return writer.refreshExisting(providerUserId, gitLabUser);
        }
    }
}
