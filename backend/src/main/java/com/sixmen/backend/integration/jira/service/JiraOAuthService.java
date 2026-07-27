package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.jira.client.JiraAuthClient;
import com.sixmen.backend.integration.jira.client.dto.JiraAccessibleResource;
import com.sixmen.backend.integration.jira.client.dto.JiraTokenResponse;
import com.sixmen.backend.integration.jira.config.JiraProperties;
import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.jira.repository.JiraConnectionDetailRepository;
import com.sixmen.backend.integration.oauth.ExternalOAuthToken;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
@Service
@RequiredArgsConstructor
public class JiraOAuthService {

    private static final String AUTHORIZE_PATH = "/authorize";
    private static final String PROVIDER = "JIRA";

    private final JiraProperties properties;
    private final JiraAuthClient authClient;
    private final JiraOAuthStateStore stateStore;
    private final ExternalOAuthTokenRepository tokenRepository;
    private final JiraConnectionDetailRepository detailRepository;
    private final OAuthTokenCipher tokenCipher;

    public String buildAuthorizeUrl(Long userId) {
        String state = stateStore.issue(userId);
        return UriComponentsBuilder.fromUriString(properties.authBaseUrl())
                .path(AUTHORIZE_PATH)
                .queryParam("audience", "api.atlassian.com")
                .queryParam("client_id", properties.clientId())
                .queryParam("scope", properties.normalizedScopes())
                .queryParam("redirect_uri", properties.redirectUri())
                .queryParam("state", state)
                .queryParam("response_type", "code")
                .queryParam("prompt", "consent")
                .build()
                .encode()
                .toUriString();
    }

    @Transactional
    public Long handleCallback(String code, String state) {
        Long userId = stateStore.consume(state);
        if (userId == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "유효하지 않은 연동 요청입니다.");
        }

        JiraTokenResponse token = authClient.exchangeCode(code);
        validateToken(token);
        JiraAccessibleResource site = resolveSite(token.accessToken());
        Instant expiresAt = Instant.now().plusSeconds(token.expiresIn());
        String accessCiphertext = tokenCipher.encrypt(token.accessToken());
        String refreshCiphertext = tokenCipher.encrypt(token.refreshToken());
        String tokenType = token.tokenType() == null || token.tokenType().isBlank()
                ? "Bearer"
                : token.tokenType();
        String scope = token.scope() == null || token.scope().isBlank()
                ? properties.normalizedScopes()
                : token.scope();

        ExternalOAuthToken existing = tokenRepository.findByUserIdAndProvider(userId, PROVIDER).orElse(null);
        if (existing == null) {
            tokenRepository.save(ExternalOAuthToken.of(
                    userId, PROVIDER, null,
                    accessCiphertext, refreshCiphertext, tokenType, scope, expiresAt));
        } else {
            existing.rotate(null, accessCiphertext, refreshCiphertext,
                    tokenType, scope, expiresAt);
        }

        detailRepository.findByOwnerId(userId)
                .ifPresentOrElse(
                        detail -> detail.changeSite(site.id(), site.url()),
                        () -> detailRepository.save(JiraConnectionDetail.builder()
                                .ownerId(userId)
                                .cloudId(site.id())
                                .siteUrl(site.url())
                                .build()));

        log.info("Jira 연동 완료: userId={}, cloudId={}, grantedScopes={}", userId, site.id(), site.scopes());
        return userId;
    }

    private void validateToken(JiraTokenResponse token) {
        if (token == null
                || token.accessToken() == null || token.accessToken().isBlank()
                || token.refreshToken() == null || token.refreshToken().isBlank()
                || token.expiresIn() == null || token.expiresIn() <= 0) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "Jira 토큰 응답이 올바르지 않습니다.");
        }
    }

    private JiraAccessibleResource resolveSite(String accessToken) {
        List<JiraAccessibleResource> resources = authClient.accessibleResources(accessToken);
        if (resources.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "접근 가능한 Jira 사이트가 없습니다. 동의 화면에서 사이트를 선택했는지 확인해 주세요.");
        }
        if (resources.size() > 1) {
            log.warn("접근 가능한 Jira 사이트가 {}개입니다. 첫 번째 사이트를 사용합니다.", resources.size());
        }
        return resources.getFirst();
    }
}
