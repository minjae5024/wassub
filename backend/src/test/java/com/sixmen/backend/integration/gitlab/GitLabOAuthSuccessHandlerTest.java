package com.sixmen.backend.integration.gitlab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import com.sixmen.backend.auth.service.OAuthLoginCodeService;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthFailureHandler;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.integration.gitlab.service.GitLabSetupAuthorizationService;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.toolaccount.service.GitLabUserAccountService;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class GitLabOAuthSuccessHandlerTest {
    @Mock OAuth2AuthorizedClientService authorizedClientService;
    @Mock
    GitLabApiClient apiClient;
    @Mock OAuthTokenCipher cipher;
    @Mock
    GitLabOAuthFailureHandler failureHandler;
    @Mock GitLabUserAccountService accountService;
    @Mock OAuthLoginCodeService loginCodeService;
    @Mock GitLabSetupAuthorizationService setupAuthorizationService;
    @Mock WorkspaceMemberRepository memberRepository;
    @Mock OAuth2AuthenticationToken oauthAuthentication;
    @Mock OAuth2AuthorizedClient authorizedClient;
    @Mock OAuth2AccessToken accessToken;

    private GitLabOAuthSuccessHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GitLabOAuthSuccessHandler(authorizedClientService, apiClient, cipher, failureHandler,
                accountService, loginCodeService, setupAuthorizationService, memberRepository,
                "http://localhost:3000");
    }

    @Test
    @DisplayName("purpose가 없는 콜백은 GitLab을 호출하지 않고 거부하며 authorized client를 정리한다")
    void callbackWithoutPurpose_isRejectedAndClearsAuthorizedClient() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID, 1L);
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT, Instant.now());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);

        when(oauthAuthentication.getAuthorizedClientRegistrationId()).thenReturn("gitlab");
        when(oauthAuthentication.getName()).thenReturn("gitlab-user");

        handler.onAuthenticationSuccess(request, new MockHttpServletResponse(), oauthAuthentication);

        verifyNoInteractions(apiClient, accountService, loginCodeService, setupAuthorizationService);
        verify(authorizedClientService, never()).loadAuthorizedClient(anyString(), anyString());
        verify(authorizedClientService).removeAuthorizedClient("gitlab", "gitlab-user");
        verify(failureHandler).onAuthenticationFailure(any(), any(), any());
        assertNull(session.getAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID));
        assertNull(session.getAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT));
    }

    @Test
    @DisplayName("워크스페이스가 있는 사용자의 LOGIN 콜백은 일회용 code만 담아 리다이렉트한다")
    void successfulLoginCallback_redirectsOnlyOneTimeCode() throws Exception {
        User user = userWithId(9L);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE, GitLabOAuthSuccessHandler.PURPOSE_LOGIN);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(oauthAuthentication.getAuthorizedClientRegistrationId()).thenReturn("gitlab");
        when(oauthAuthentication.getName()).thenReturn("gitlab-user");
        when(authorizedClientService.loadAuthorizedClient("gitlab", "gitlab-user")).thenReturn(authorizedClient);
        when(authorizedClient.getAccessToken()).thenReturn(accessToken);
        when(accessToken.getTokenValue()).thenReturn("access-token");
        when(apiClient.findCurrentUser("access-token"))
                .thenReturn(new GitLabApiClient.GitLabUser(9L, "gitlab", "GitLab User", "gitlab@example.com", "https://avatar"));
        when(accountService.findOrCreate(any())).thenReturn(user);
        when(loginCodeService.issue(9L)).thenReturn("one-time-code");
        when(memberRepository.findAllByUserId(9L)).thenReturn(List.of(mock(WorkspaceMember.class)));

        handler.onAuthenticationSuccess(request, response, oauthAuthentication);

        assertThat(response.getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/callback?code=one-time-code");
        verifyNoInteractions(setupAuthorizationService);
        verify(authorizedClientService).removeAuthorizedClient("gitlab", "gitlab-user");
        assertNull(session.getAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE));
    }

    @Test
    @DisplayName("워크스페이스가 없는 사용자의 LOGIN 콜백은 setupTicket을 함께 담아 리다이렉트한다")
    void loginCallbackWithoutWorkspace_alsoIssuesSetupTicket() throws Exception {
        User user = userWithId(9L);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE, GitLabOAuthSuccessHandler.PURPOSE_LOGIN);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(oauthAuthentication.getAuthorizedClientRegistrationId()).thenReturn("gitlab");
        when(oauthAuthentication.getName()).thenReturn("gitlab-user");
        when(authorizedClientService.loadAuthorizedClient("gitlab", "gitlab-user")).thenReturn(authorizedClient);
        when(authorizedClient.getAccessToken()).thenReturn(accessToken);
        when(accessToken.getTokenValue()).thenReturn("gitlab-access-token");
        when(apiClient.findCurrentUser("gitlab-access-token"))
                .thenReturn(new GitLabApiClient.GitLabUser(9L, "gitlab", "GitLab User", "gitlab@example.com", "https://avatar"));
        when(accountService.findOrCreate(any())).thenReturn(user);
        when(loginCodeService.issue(9L)).thenReturn("one-time-code");
        when(memberRepository.findAllByUserId(9L)).thenReturn(List.of());
        when(cipher.encrypt("gitlab-access-token")).thenReturn("encrypted-token");

        handler.onAuthenticationSuccess(request, response, oauthAuthentication);

        assertThat(response.getRedirectedUrl())
                .startsWith("http://localhost:3000/auth/callback?code=one-time-code&setupTicket=");
        verify(setupAuthorizationService).store(any(), eq(9L), eq("encrypted-token"));
        verify(authorizedClientService).removeAuthorizedClient("gitlab", "gitlab-user");
    }

    @Test
    @DisplayName("LOGIN 콜백에서 authorized client가 불완전하면 실패 핸들러로 위임한다")
    void incompleteAuthorizedClientForLogin_delegatesToFailureHandler() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE, GitLabOAuthSuccessHandler.PURPOSE_LOGIN);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);

        when(oauthAuthentication.getAuthorizedClientRegistrationId()).thenReturn("gitlab");
        when(oauthAuthentication.getName()).thenReturn("gitlab-user");
        when(authorizedClientService.loadAuthorizedClient("gitlab", "gitlab-user")).thenReturn(null);

        handler.onAuthenticationSuccess(request, new MockHttpServletResponse(), oauthAuthentication);

        verifyNoInteractions(apiClient, accountService, loginCodeService);
        verify(failureHandler).onAuthenticationFailure(any(), any(), any());
        assertNull(session.getAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE));
    }

    private User userWithId(long id) {
        User user = User.create("gitlab-user", "gitlab@example.com");
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
