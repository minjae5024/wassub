package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.exception.GitLabIntegrationException;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.oauth.ExternalOAuthToken;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import java.time.Instant;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 저장된 외부 도구 토큰을 만료 5분 전 사전 갱신해 반환한다.
 *
 * <p><b>현재 호출부가 없다.</b> GitLab은 로그인 수단이 되어 장기 토큰을 저장하지 않으므로
 * ({@code ADR-0005}, setup ticket 방식) {@code external_oauth_tokens}에 GITLAB 행이 생기지 않는다.
 * Jira·Notion이 이 테이블을 쓰기 시작할 때 사전 갱신 방식의 참조 구현으로 남겨둔다.
 */
@Service
@RequiredArgsConstructor
public class GitLabTokenService {
    private static final String PROVIDER = "GITLAB";
    private final ExternalOAuthTokenRepository repository;
    private final OAuthTokenCipher cipher;
    private final GitLabApiClient apiClient;

    @Transactional
    public String getValidAccessToken(Long userId) {
        ExternalOAuthToken token = repository.findByUserIdAndProvider(userId, PROVIDER)
                .orElseThrow(() -> new GitLabIntegrationException("GitLab is not connected"));
        if (!token.getExpiresAt().minus(Duration.ofMinutes(5)).isBefore(Instant.now())) return cipher.decrypt(token.getEncryptedAccessToken());
        String refreshToken = cipher.decrypt(token.getEncryptedRefreshToken());
        GitLabApiClient.GitLabTokenResponse refreshed = apiClient.exchangeRefreshToken(refreshToken);
        if (refreshed.expiresIn() <= 0 || refreshed.accessToken().isBlank() || refreshed.refreshToken().isBlank()) {
            throw new GitLabIntegrationException("GitLab token refresh response is invalid");
        }
        String encryptedAccess = cipher.encrypt(refreshed.accessToken());
        String encryptedRefresh = cipher.encrypt(refreshed.refreshToken());
        token.rotate(token.getProviderId(), encryptedAccess, encryptedRefresh,
                refreshed.tokenType() == null || refreshed.tokenType().isBlank() ? "Bearer" : refreshed.tokenType(),
                refreshed.scope() == null ? "" : refreshed.scope(), Instant.now().plusSeconds(refreshed.expiresIn()));
        try {
            repository.saveAndFlush(token);
        } catch (RuntimeException e) {
            throw new GitLabIntegrationException("GitLab token persistence failed; re-link required", e);
        }
        // ponytail: concurrent refresh coordination is intentionally deferred until measured need.
        return refreshed.accessToken();
    }
}
