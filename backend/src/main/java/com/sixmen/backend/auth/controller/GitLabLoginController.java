package com.sixmen.backend.auth.controller;

import com.sixmen.backend.auth.dto.OAuthAuthorizationResponse;
import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Instant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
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

    // Why: 브라우저 링크 이동으로는 Authorization 헤더를 보낼 수 없어 인증이 필요한 GET 진입점을
    // <a href>로 열 수 없다. 인증된 POST로 세션에 목적을 심고, 이어질 이동 주소를 응답으로 준다.
    // 세션 쿠키가 이미 붙어 있으므로 다음 이동에서 이 세션이 그대로 이어진다.
    @Override
    @PostMapping("/gitlab/workspace-setup")
    public ApiResponse<OAuthAuthorizationResponse> workspaceSetup(@AuthenticationPrincipal Long userId,
                                                                  HttpSession session) {
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE,
                GitLabOAuthSuccessHandler.PURPOSE_WORKSPACE_SETUP);
        // Why: 콜백에서 GitLab 인증 주체가 이 요청을 시작한 사용자와 같은지 대조하기 위해 남긴다.
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID, userId);
        session.setAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT, Instant.now());
        return ApiResponse.success(new OAuthAuthorizationResponse("/oauth2/authorization/gitlab"));
    }
}
