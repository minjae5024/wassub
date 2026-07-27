package com.sixmen.backend.integration.gitlab.controller;

import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Instant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GitLabOAuthController implements GitLabOAuthApi {
    @Override
    @GetMapping("/api/integrations/gitlab/connect")
    public void connect(@AuthenticationPrincipal Long userId, HttpSession session,
                        HttpServletResponse response) throws IOException {
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID, userId);
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT, Instant.now());
        response.sendRedirect("/oauth2/authorization/gitlab");
    }
}
