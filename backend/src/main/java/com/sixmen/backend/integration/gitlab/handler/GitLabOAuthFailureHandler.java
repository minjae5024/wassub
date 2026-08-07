package com.sixmen.backend.integration.gitlab.handler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class GitLabOAuthFailureHandler implements AuthenticationFailureHandler {
    private static final String LOGIN_CALLBACK_PATH = "/auth/callback";

    private final String frontendBaseUrl;

    public GitLabOAuthFailureHandler(@Value("${app.frontend-base-url}") String frontendBaseUrl) {
        this.frontendBaseUrl = frontendBaseUrl;
    }

    // Why: 유일한 목적(LOGIN)이 브라우저 리다이렉트 흐름이다.
    // 콜백 실패에 JSON을 쓰면 사용자는 네비게이션 도중 원시 응답 문서를 보게 된다.
    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        clear(request.getSession(false));
        String redirectUrl = UriComponentsBuilder.fromUriString(frontendBaseUrl)
                .path(LOGIN_CALLBACK_PATH).queryParam("error", "gitlab_oauth_failed").toUriString();
        response.sendRedirect(redirectUrl);
    }

    void clear(HttpSession session) {
        if (session == null) return;
        session.removeAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID);
        session.removeAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT);
        session.removeAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE);
    }
}
