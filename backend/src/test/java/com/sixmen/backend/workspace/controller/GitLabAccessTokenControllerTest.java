package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.gitlab.service.GitLabAccessTokenService;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenResponse;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenRotateResponse;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class GitLabAccessTokenControllerTest {

    private static final long WORKSPACE_ID = 10L;
    private static final String STATUS_PATH = "/api/workspaces/10/gitlab/access-token";
    private static final String ROTATE_PATH = "/api/workspaces/10/gitlab/access-token/rotate";
    private static final Instant EXPIRES_AT = Instant.parse("2026-08-18T00:00:00Z");

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtTokenProvider tokenProvider;

    @MockitoBean private GitLabAccessTokenService accessTokenService;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("PAT User", "pat@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("AT 없이 PAT 상태를 조회하면 401을 반환한다")
    void getStatus_requiresServiceJwt() throws Exception {
        mockMvc.perform(get(STATUS_PATH))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("멤버가 PAT 상태를 조회하면 토큰 원문 없이 메타데이터만 반환한다")
    void getStatus_member_returnsMetadataWithoutRawToken() throws Exception {
        when(accessTokenService.getStatus(userId, WORKSPACE_ID))
                .thenReturn(new GitLabAccessTokenResponse(44150L, EXPIRES_AT, true));

        mockMvc.perform(get(STATUS_PATH).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessTokenId").value(44150))
                .andExpect(jsonPath("$.data.active").value(true))
                .andExpect(jsonPath("$.data.expiresAt").exists())
                .andExpect(jsonPath("$.data.token").doesNotExist());
    }

    @Test
    @DisplayName("미참여 사용자가 PAT 상태를 조회하면 403을 반환한다")
    void getStatus_nonMember_returnsForbidden() throws Exception {
        when(accessTokenService.getStatus(userId, WORKSPACE_ID)).thenThrow(
                new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.NOT_MEMBER));

        mockMvc.perform(get(STATUS_PATH).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("PAT가 만료된 워크스페이스의 상태를 조회하면 409를 반환한다")
    void getStatus_accessTokenExpired_returnsConflict() throws Exception {
        when(accessTokenService.getStatus(userId, WORKSPACE_ID)).thenThrow(
                new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.ACCESS_TOKEN_EXPIRED));

        mockMvc.perform(get(STATUS_PATH).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("AT 없이 rotate를 요청하면 401을 반환한다")
    void rotate_requiresServiceJwt() throws Exception {
        mockMvc.perform(post(ROTATE_PATH))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("OWNER가 rotate하면 갱신된 만료일을 반환하고 토큰 원문은 담지 않는다")
    void rotate_owner_returnsRotatedMetadata() throws Exception {
        when(accessTokenService.rotate(userId, WORKSPACE_ID))
                .thenReturn(new GitLabAccessTokenRotateResponse(44151L, EXPIRES_AT, true));

        mockMvc.perform(post(ROTATE_PATH).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessTokenId").value(44151))
                .andExpect(jsonPath("$.data.rotated").value(true))
                .andExpect(jsonPath("$.data.token").doesNotExist());
    }

    @Test
    @DisplayName("OWNER가 아닌 멤버가 rotate하면 403을 반환한다")
    void rotate_notOwner_returnsForbidden() throws Exception {
        when(accessTokenService.rotate(userId, WORKSPACE_ID)).thenThrow(
                new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.NOT_OWNER));

        mockMvc.perform(post(ROTATE_PATH).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }
}
