package com.sixmen.backend.integration.oauth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

@DataJpaTest
class ExternalOAuthTokenRepositoryTest {

    @Autowired
    private ExternalOAuthTokenRepository repository;

    @Test
    @DisplayName("Jira는 providerId 없이 서로 다른 사용자가 각각 연동할 수 있다")
    void allowsMultipleJiraTokensWithNullProviderId() {
        repository.saveAndFlush(token(1L));
        repository.saveAndFlush(token(2L));

        assertThat(repository.findByUserIdAndProvider(1L, "JIRA")).isPresent();
        assertThat(repository.findByUserIdAndProvider(2L, "JIRA")).isPresent();
    }

    private ExternalOAuthToken token(Long userId) {
        return ExternalOAuthToken.of(
                userId,
                "JIRA",
                null,
                "encrypted-access-" + userId,
                "encrypted-refresh-" + userId,
                "Bearer",
                "read:jira-work",
                Instant.now().plusSeconds(3600));
    }
}
