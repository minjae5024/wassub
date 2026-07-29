package com.sixmen.backend.auth.controller;

import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/oauth")
public class GitLabLoginController implements GitLabLoginApi {
    @Override
    @GetMapping("/gitlab")
    public void login(HttpSession session, HttpServletResponse response) throws IOException {
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE, GitLabOAuthSuccessHandler.PURPOSE_LOGIN);
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT, Instant.now());
        response.sendRedirect("/oauth2/authorization/gitlab");
    }
}
