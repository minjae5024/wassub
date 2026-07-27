package com.sixmen.backend.integration.gitlab;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.verify;

import com.sixmen.backend.global.security.SecurityErrorResponseSender;
import java.time.Instant;

import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthFailureHandler;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.AuthenticationException;

@ExtendWith(MockitoExtension.class)
class GitLabOAuthFailureHandlerTest {
    @Mock SecurityErrorResponseSender sender;
    @Mock AuthenticationException exception;

    private GitLabOAuthFailureHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GitLabOAuthFailureHandler(sender);
    }

    @Test
    void sends_common_error_response_and_clears_oauth_session_attributes() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID, 1L);
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT, Instant.now());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(request, response, exception);

        verify(sender).send(response, HttpStatus.BAD_GATEWAY, "GitLab OAuth 연동에 실패했습니다.", request);
        assertNull(session.getAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID));
        assertNull(session.getAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT));
    }
}
