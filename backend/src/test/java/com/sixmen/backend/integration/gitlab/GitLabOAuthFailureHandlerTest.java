package com.sixmen.backend.integration.gitlab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;

import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthFailureHandler;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

class GitLabOAuthFailureHandlerTest {

    private GitLabOAuthFailureHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GitLabOAuthFailureHandler("http://localhost:3000");
    }

    @Test
    @DisplayName("LOGIN 목적 실패 시 세션을 정리하고 고정된 에러 코드로 로그인 콜백으로 리다이렉트한다")
    void loginFailure_clearsContextAndRedirectsFixedErrorCode() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE, GitLabOAuthSuccessHandler.PURPOSE_LOGIN);
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT, Instant.now());
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(requestWith(session), response, new OAuth2AuthenticationException("x"));

        assertNull(session.getAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE));
        assertNull(session.getAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT));
        assertEquals("http://localhost:3000/auth/callback?error=gitlab_oauth_failed", response.getRedirectedUrl());
    }

    @Test
    @DisplayName("purpose를 알 수 없는 실패도 JSON이 아니라 로그인 콜백 리다이렉트로 끝난다")
    void unknownPurposeFailure_redirectsToLoginCallbackInsteadOfJson() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(new MockHttpServletRequest(), response, new OAuth2AuthenticationException("x"));

        assertEquals("http://localhost:3000/auth/callback?error=gitlab_oauth_failed", response.getRedirectedUrl());
    }

    private MockHttpServletRequest requestWith(MockHttpSession session) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        return request;
    }
}
