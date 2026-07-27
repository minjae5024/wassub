package com.sixmen.backend.integration.gitlab.handler;

import com.sixmen.backend.global.security.SecurityErrorResponseSender;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GitLabOAuthFailureHandler implements AuthenticationFailureHandler {
    private final SecurityErrorResponseSender sender;
    @Override public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                                  AuthenticationException exception) throws IOException {
        clear(request);
        sender.send(response, HttpStatus.BAD_GATEWAY, "GitLab OAuth 연동에 실패했습니다.", request);
    }
    void clear(HttpServletRequest request) {
        if (request.getSession(false) == null) return;
        request.getSession(false).removeAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID);
        request.getSession(false).removeAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT);
    }
}
