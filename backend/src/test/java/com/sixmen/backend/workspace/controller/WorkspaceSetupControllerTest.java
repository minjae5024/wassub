package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.integration.gitlab.exception.SetupTicketInvalidException;
import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import com.sixmen.backend.integration.gitlab.service.GitLabProjectDiscoveryService;
import com.sixmen.backend.integration.gitlab.service.GitLabSetupAuthorizationService;
import com.sixmen.backend.integration.gitlab.service.dto.ProjectCandidateResponse;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import org.hamcrest.Matchers;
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
class WorkspaceSetupControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtTokenProvider tokenProvider;

    @MockitoBean private GitLabSetupAuthorizationService setupAuthorizationService;
    @MockitoBean private GitLabProjectDiscoveryService discoveryService;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("Discovery User", "discovery@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("AT 없이 후보 목록을 조회하면 401을 반환한다")
    void projects_requiresServiceJwt() throws Exception {
        mockMvc.perform(get("/api/workspaces/setup/projects").param("ticket", "some-ticket"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("ticket 소유자가 조회하면 추천 프로젝트 후보 목록을 반환한다")
    void projects_returnsRecommendedCandidatesForTicketOwner() throws Exception {
        when(setupAuthorizationService.accessTokenFor(userId, "ticket")).thenReturn("gitlab-access-token");
        when(discoveryService.recommend("gitlab-access-token")).thenReturn(List.of(
                new ProjectCandidateResponse(502L, "S15P11A502", 44L, "s15-webmobile1-sub1",
                        Instant.parse("2026-07-25T10:00:00Z"), 170, false)));

        mockMvc.perform(get("/api/workspaces/setup/projects").param("ticket", "ticket")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].projectId").value(502))
                .andExpect(jsonPath("$.data[0].selected").value(false));
    }

    // Why: 401로 내려보내면 클라이언트가 로그인 만료로 오인해 refresh 를 시도하고, 실패 시
    // 저장된 AT/RT 까지 지운다. ticket 만료는 로그인 상태와 무관하므로 410 으로 구분한다.
    @Test
    @DisplayName("무효한 ticket으로 조회하면 410을 반환한다")
    void projects_invalidTicket_returnsGone() throws Exception {
        when(setupAuthorizationService.accessTokenFor(userId, "bad-ticket"))
                .thenThrow(new SetupTicketInvalidException());

        mockMvc.perform(get("/api/workspaces/setup/projects").param("ticket", "bad-ticket")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isGone());
    }
}
