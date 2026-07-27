package com.sixmen.backend.integration.gitlab;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthFailureHandler;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import com.sixmen.backend.integration.oauth.ExternalOAuthToken;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class GitLabOAuthSuccessHandlerTest {
    @Mock OAuth2AuthorizedClientService authorizedClientService;
    @Mock
    GitLabApiClient apiClient;
    @Mock ExternalOAuthTokenRepository repository;
    @Mock OAuthTokenCipher cipher;
    @Mock
    GitLabOAuthFailureHandler failureHandler;
    @Mock ObjectMapper objectMapper;
    @Mock OAuth2AuthenticationToken oauthAuthentication;
    @Mock OAuth2AuthorizedClient authorizedClient;
    @Mock OAuth2AccessToken accessToken;
    @Mock OAuth2RefreshToken refreshToken;

    private GitLabOAuthSuccessHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GitLabOAuthSuccessHandler(authorizedClientService, apiClient, repository, cipher,
                failureHandler, objectMapper);
    }

    @Test
    void expired_callback_is_rejected_before_gitlab_calls() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID, 1L);
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT,
                Instant.now().minus(Duration.ofMinutes(6)));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);

        handler.onAuthenticationSuccess(request, new MockHttpServletResponse(), oauthAuthentication);

        verifyNoInteractions(authorizedClientService, apiClient, repository);
        verify(failureHandler).onAuthenticationFailure(any(), any(), any());
        assertNull(session.getAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID));
        assertNull(session.getAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT));
    }

    @Test
    void relink_with_another_gitlab_account_rotates_provider_id() throws Exception {
        ExternalOAuthToken token = ExternalOAuthToken.of(1L, "GITLAB", "11", "old-access", "old-refresh",
                "Bearer", "api", Instant.now().plusSeconds(60));
        when(repository.findByUserIdAndProvider(1L, "GITLAB")).thenReturn(Optional.of(token));
        when(repository.findByProviderAndProviderId("GITLAB", "22")).thenReturn(Optional.empty());
        prepareSuccessfulCallback(22L);
        when(accessToken.getScopes()).thenReturn(Set.of("api"));
        when(accessToken.getTokenType()).thenReturn(OAuth2AccessToken.TokenType.BEARER);
        when(refreshToken.getTokenValue()).thenReturn("refresh-token");
        when(cipher.encrypt("access-token")).thenReturn("encrypted-access");
        when(cipher.encrypt("refresh-token")).thenReturn("encrypted-refresh");
        when(objectMapper.writeValueAsString(any())).thenReturn("{}");

        handler.onAuthenticationSuccess(requestWithValidSession(), new MockHttpServletResponse(), oauthAuthentication);

        org.junit.jupiter.api.Assertions.assertEquals("22", token.getProviderId());
        verify(repository).save(token);
    }

    @Test
    void relink_rejects_gitlab_account_owned_by_another_user() throws Exception {
        ExternalOAuthToken linkedToAnotherUser = ExternalOAuthToken.of(2L, "GITLAB", "22", "access", "refresh",
                "Bearer", "api", Instant.now().plusSeconds(60));
        when(repository.findByUserIdAndProvider(1L, "GITLAB")).thenReturn(Optional.empty());
        when(repository.findByProviderAndProviderId("GITLAB", "22")).thenReturn(Optional.of(linkedToAnotherUser));
        prepareSuccessfulCallback(22L);

        handler.onAuthenticationSuccess(requestWithValidSession(), new MockHttpServletResponse(), oauthAuthentication);

        verify(repository, never()).save(org.mockito.ArgumentMatchers.any());
        verify(failureHandler).onAuthenticationFailure(any(), any(), any());
    }

    private void prepareSuccessfulCallback(long gitLabUserId) throws Exception {
        when(oauthAuthentication.getAuthorizedClientRegistrationId()).thenReturn("gitlab");
        when(oauthAuthentication.getName()).thenReturn("gitlab-user");
        when(authorizedClientService.loadAuthorizedClient("gitlab", "gitlab-user")).thenReturn(authorizedClient);
        when(authorizedClient.getAccessToken()).thenReturn(accessToken);
        when(authorizedClient.getRefreshToken()).thenReturn(refreshToken);
        when(accessToken.getTokenValue()).thenReturn("access-token");
        when(accessToken.getExpiresAt()).thenReturn(Instant.now().plus(Duration.ofHours(1)));
        when(apiClient.findCurrentUser("access-token")).thenReturn(new GitLabApiClient.GitLabUser(gitLabUserId, "gitlab"));
    }

    private MockHttpServletRequest requestWithValidSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID, 1L);
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT, Instant.now());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        return request;
    }
}
