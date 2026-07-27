package com.sixmen.backend.integration.gitlab.handler;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.exception.GitLabIntegrationException;
import com.sixmen.backend.integration.oauth.ExternalOAuthToken;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Component
@Slf4j
public class GitLabOAuthSuccessHandler implements AuthenticationSuccessHandler {
    public static final String SESSION_USER_ID = "gitlab.oauth.user-id";
    public static final String SESSION_STARTED_AT = "gitlab.oauth.started-at";
    private static final String PROVIDER = "GITLAB";
    private static final Duration CALLBACK_TTL = Duration.ofMinutes(5);
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final GitLabApiClient apiClient;
    private final ExternalOAuthTokenRepository repository;
    private final OAuthTokenCipher cipher;
    private final GitLabOAuthFailureHandler failureHandler;
    private final ObjectMapper objectMapper;

    public GitLabOAuthSuccessHandler(OAuth2AuthorizedClientService authorizedClientService, GitLabApiClient apiClient,
                                     ExternalOAuthTokenRepository repository, OAuthTokenCipher cipher,
                                     GitLabOAuthFailureHandler failureHandler, ObjectMapper objectMapper) {
        this.authorizedClientService = authorizedClientService; this.apiClient = apiClient;
        this.repository = repository; this.cipher = cipher; this.failureHandler = failureHandler; this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        try {
            if (!(authentication instanceof OAuth2AuthenticationToken oauth)) throw new GitLabIntegrationException("Invalid OAuth authentication");
            HttpSession session = request.getSession(false);
            Long userId = session == null ? null : (Long) session.getAttribute(SESSION_USER_ID);
            if (userId == null) throw new GitLabIntegrationException("OAuth user context is missing");
            Instant startedAt = (Instant) session.getAttribute(SESSION_STARTED_AT);
            if (startedAt == null || Instant.now().isAfter(startedAt.plus(CALLBACK_TTL))) {
                clear(session);
                throw new GitLabIntegrationException("OAuth connection has expired");
            }
            OAuth2AuthorizedClient client = authorizedClientService.loadAuthorizedClient(
                    oauth.getAuthorizedClientRegistrationId(), oauth.getName());
            if (client == null || client.getAccessToken() == null || client.getRefreshToken() == null) {
                throw new GitLabIntegrationException("OAuth token response is incomplete");
            }
            OAuth2AccessToken access = client.getAccessToken();
            OAuth2RefreshToken refresh = client.getRefreshToken();
            if (access.getExpiresAt() == null) throw new GitLabIntegrationException("OAuth token expiry is missing");
            GitLabApiClient.GitLabUser gitLabUser = apiClient.findCurrentUser(access.getTokenValue());
            ExternalOAuthToken token = repository.findByUserIdAndProvider(userId, PROVIDER).orElse(null);
            repository.findByProviderAndProviderId(PROVIDER, String.valueOf(gitLabUser.id())).ifPresent(existing -> {
                if (!existing.getUserId().equals(userId)) throw new GitLabIntegrationException("GitLab account is already linked");
            });
            String scope = access.getScopes() == null ? "" : access.getScopes().stream().sorted().collect(Collectors.joining(","));
            String tokenType = access.getTokenType() == null ? "Bearer" : access.getTokenType().getValue();
            if (token == null) {
                repository.save(ExternalOAuthToken.of(userId, PROVIDER, String.valueOf(gitLabUser.id()),
                        cipher.encrypt(access.getTokenValue()), cipher.encrypt(refresh.getTokenValue()),
                        tokenType, scope, access.getExpiresAt()));
            } else {
                token.rotate(String.valueOf(gitLabUser.id()), cipher.encrypt(access.getTokenValue()), cipher.encrypt(refresh.getTokenValue()),
                        tokenType, scope, access.getExpiresAt());
                repository.save(token);
            }
            clear(session);
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write(objectMapper.writeValueAsString(
                    ApiResponse.success("GitLab 연동이 완료되었습니다.", null)));
        } catch (RuntimeException e) {
            log.warn("GitLab OAuth integration failed", e);
            failureHandler.onAuthenticationFailure(request, response,
                    new AuthenticationServiceException("GitLab OAuth integration failed", e));
        }
    }
    private void clear(HttpSession session) {
        if (session == null) return;
        session.removeAttribute(SESSION_USER_ID);
        session.removeAttribute(SESSION_STARTED_AT);
    }
}
