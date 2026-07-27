package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.client.JiraAuthClient;
import com.sixmen.backend.integration.jira.client.dto.JiraTokenResponse;
import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import com.sixmen.backend.integration.jira.exception.JiraNotConnectedException;
import com.sixmen.backend.integration.jira.repository.JiraConnectionDetailRepository;
import com.sixmen.backend.integration.oauth.ExternalOAuthToken;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class JiraTokenService {

    private static final String PROVIDER = "JIRA";
    private static final Duration EXPIRY_LEEWAY = Duration.ofMinutes(2);

    private final ExternalOAuthTokenRepository tokenRepository;
    private final JiraConnectionDetailRepository detailRepository;
    private final JiraAuthClient authClient;
    private final OAuthTokenCipher tokenCipher;

    @Transactional
    public JiraAccessContext accessContext(Long userId) {
        ExternalOAuthToken token = requireToken(userId);
        if (token.isAccessTokenExpiring(Instant.now(), EXPIRY_LEEWAY)) {
            token = requireTokenForUpdate(userId);
            if (token.isAccessTokenExpiring(Instant.now(), EXPIRY_LEEWAY)) {
                refreshTokens(token, userId);
            }
        }
        return toContext(token, userId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public JiraAccessContext forceRefresh(Long userId) {
        ExternalOAuthToken token = requireTokenForUpdate(userId);
        refreshTokens(token, userId);
        return toContext(token, userId);
    }

    private void refreshTokens(ExternalOAuthToken tokenEntity, Long userId) {
        String refreshToken = tokenCipher.decrypt(tokenEntity.getEncryptedRefreshToken());
        if (refreshToken == null || refreshToken.isBlank()) {
            log.warn("Jira refresh token이 없어 갱신할 수 없습니다. userId={}", userId);
            throw JiraApiException.unauthorized();
        }

        JiraTokenResponse token = authClient.refresh(refreshToken);
        if (token == null
                || token.accessToken() == null || token.accessToken().isBlank()
                || token.expiresIn() == null || token.expiresIn() <= 0) {
            throw new JiraApiException(HttpStatus.BAD_GATEWAY, "Jira 토큰 응답이 올바르지 않습니다.");
        }

        String encryptedRefresh = token.refreshToken() == null || token.refreshToken().isBlank()
                ? null
                : tokenCipher.encrypt(token.refreshToken());
        tokenEntity.rotate(
                tokenEntity.getProviderId(),
                tokenCipher.encrypt(token.accessToken()),
                encryptedRefresh,
                token.tokenType() == null || token.tokenType().isBlank()
                        ? tokenEntity.getTokenType()
                        : token.tokenType(),
                token.scope() == null || token.scope().isBlank()
                        ? tokenEntity.getScope()
                        : token.scope(),
                Instant.now().plusSeconds(token.expiresIn()));
        log.info("Jira 토큰 갱신 완료: userId={}", userId);
    }

    private ExternalOAuthToken requireToken(Long userId) {
        return tokenRepository.findByUserIdAndProvider(userId, PROVIDER)
                .orElseThrow(JiraNotConnectedException::new);
    }

    private ExternalOAuthToken requireTokenForUpdate(Long userId) {
        return tokenRepository.findByUserIdAndProviderForUpdate(userId, PROVIDER)
                .orElseThrow(JiraNotConnectedException::new);
    }

    private JiraAccessContext toContext(ExternalOAuthToken token, Long userId) {
        JiraConnectionDetail detail = detailRepository.findByOwnerId(userId)
                .orElseThrow(JiraNotConnectedException::new);
        return new JiraAccessContext(
                tokenCipher.decrypt(token.getEncryptedAccessToken()),
                detail.getCloudId(),
                detail.getSiteUrl());
    }
}
