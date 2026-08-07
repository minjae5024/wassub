package com.sixmen.backend.user.toolaccount.service;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabUser;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GitLabUserAccountWriter {

    static final String INSTANCE_ID = "lab.ssafy.com";

    private final UserRepository userRepository;
    private final UserToolAccountRepository accountRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public User createNew(GitLabUser gitLabUser) {
        User user = userRepository.save(User.create(gitLabUser.username(), gitLabUser.email()));
        UserToolAccount account = UserToolAccount.create(
                user, ToolProvider.GITLAB, INSTANCE_ID, Long.toString(gitLabUser.id()),
                gitLabUser.username(), gitLabUser.name(), gitLabUser.email(), gitLabUser.avatarUrl());
        accountRepository.saveAndFlush(account);
        return user;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public User refreshExisting(String providerUserId, GitLabUser gitLabUser) {
        UserToolAccount account = accountRepository
                .findByProviderAndInstanceIdAndProviderUserId(ToolProvider.GITLAB, INSTANCE_ID, providerUserId)
                .orElseThrow();
        account.refreshProfile(gitLabUser.username(), gitLabUser.name(), gitLabUser.email(), gitLabUser.avatarUrl());
        return userRepository.findById(account.getUserId()).orElseThrow();
    }
}
