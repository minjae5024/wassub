package com.sixmen.backend.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.instanceOf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GitLabLoginControllerTest {
    @Autowired MockMvc mockMvc;
    @Autowired RequestMappingHandlerMapping handlerMapping;

    @Test
    @DisplayName("login 호출 시 GitLab OAuth로 리다이렉트하고 세션에 로그인 목적을 저장한다")
    void login_redirectsToOauthAndStoresLoginPurposeInSession() throws Exception {
        mockMvc.perform(get("/api/auth/oauth/gitlab"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/oauth2/authorization/gitlab"))
                .andExpect(request().sessionAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE,
                        GitLabOAuthSuccessHandler.PURPOSE_LOGIN))
                .andExpect(request().sessionAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT,
                        instanceOf(Instant.class)));
    }

    @Test
    @DisplayName("제거된 연동 시작 경로는 핸들러 매핑에 존재하지 않는다")
    void removedConnectPath_hasNoHandlerMapping() {
        assertThat(mappedPaths()).doesNotContain("/api/integrations/gitlab/connect");
    }

    @Test
    @DisplayName("GitLab 로그인 경로는 핸들러 매핑에 존재한다")
    void loginPath_hasHandlerMapping() {
        assertThat(mappedPaths()).contains("/api/auth/oauth/gitlab");
    }

    @Test
    @DisplayName("워크스페이스 추가 인증 경로는 핸들러 매핑에 존재한다")
    void workspaceSetupPath_hasHandlerMapping() {
        assertThat(mappedPaths()).contains("/api/auth/oauth/gitlab/workspace-setup");
    }

    @Test
    @DisplayName("워크스페이스 추가 인증은 인증 없이 호출하면 401을 반환한다")
    void workspaceSetup_withoutAuthentication_returnsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/auth/oauth/gitlab/workspace-setup").with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("워크스페이스 추가 인증 호출 시 세션에 WORKSPACE_SETUP 목적과 요청자 ID를 저장한다")
    void workspaceSetup_authenticated_storesPurposeAndUserIdInSession() throws Exception {
        mockMvc.perform(post("/api/auth/oauth/gitlab/workspace-setup")
                        .with(csrf())
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                42L, null, java.util.List.of()))))
                .andExpect(status().isOk())
                .andExpect(request().sessionAttribute(GitLabOAuthSuccessHandler.SESSION_PURPOSE,
                        GitLabOAuthSuccessHandler.PURPOSE_WORKSPACE_SETUP))
                .andExpect(request().sessionAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID, 42L));
    }

    @Test
    @DisplayName("워크스페이스 추가 인증은 이동할 GitLab 인가 주소를 반환한다")
    void workspaceSetup_authenticated_returnsAuthorizationUrl() throws Exception {
        mockMvc.perform(post("/api/auth/oauth/gitlab/workspace-setup")
                        .with(csrf())
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                42L, null, java.util.List.of()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authorizationUrl").value("/oauth2/authorization/gitlab"));
    }

    private java.util.Set<String> mappedPaths() {
        return handlerMapping.getHandlerMethods().keySet().stream()
                .filter(info -> info.getPathPatternsCondition() != null)
                .flatMap(info -> info.getPathPatternsCondition().getPatternValues().stream())
                .collect(java.util.stream.Collectors.toSet());
    }
}
