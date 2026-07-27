package com.sixmen.backend.integration.gitlab;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.exception.GitLabIntegrationException;
import com.sixmen.backend.integration.gitlab.service.GitLabTokenService;
import com.sixmen.backend.integration.oauth.ExternalOAuthToken;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GitLabTokenServiceTest {
    @Mock ExternalOAuthTokenRepository repository;
    @Mock OAuthTokenCipher cipher;
    @Mock
    GitLabApiClient apiClient;

    private GitLabTokenService service;

    @BeforeEach
    void setUp() {
        service = new GitLabTokenService(repository, cipher, apiClient);
    }

    @Test
    void refresh_persistence_failure_requires_relink_without_retrying_gitlab() {
        ExternalOAuthToken token = ExternalOAuthToken.of(1L, "GITLAB", "22", "access", "refresh",
                "Bearer", "api", Instant.now().minusSeconds(1));
        when(repository.findByUserIdAndProvider(1L, "GITLAB")).thenReturn(Optional.of(token));
        when(cipher.decrypt("refresh")).thenReturn("refresh-token");
        when(apiClient.exchangeRefreshToken("refresh-token"))
                .thenReturn(new GitLabApiClient.GitLabTokenResponse("new-access", "new-refresh", "Bearer", 3600, "api"));
        when(cipher.encrypt("new-access")).thenReturn("encrypted-access");
        when(cipher.encrypt("new-refresh")).thenReturn("encrypted-refresh");
        when(repository.saveAndFlush(token)).thenThrow(new RuntimeException("database unavailable"));

        assertThrows(GitLabIntegrationException.class, () -> service.getValidAccessToken(1L));

        verify(apiClient).exchangeRefreshToken("refresh-token");
        verify(repository).saveAndFlush(token);
    }
}
