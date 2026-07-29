package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.gitlab.service.GitLabProjectDashboardService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabLanguageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabMemberResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectEventResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectResponse;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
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
class GitLabProjectDashboardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private GitLabProjectDashboardService service;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("Project Dashboard User", "project-dashboard@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("프로젝트 대시보드 controller_project 조회_요약 DTO를 반환한다")
    void project_success_returnsProjectResponse() throws Exception {
        when(service.project(userId, 10L)).thenReturn(new GitLabProjectResponse(
                502L, "S15P11A502", "s15/S15P11A502", "dashboard", "main", "private",
                false, Instant.parse("2026-07-25T10:00:00Z"), "https://lab.ssafy.com/project"
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/project", 10L)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.projectId").value(502))
                .andExpect(jsonPath("$.data.defaultBranch").value("main"));
    }

    @Test
    @DisplayName("프로젝트 대시보드 controller_languages 조회_언어 목록을 반환한다")
    void languages_success_returnsLanguageList() throws Exception {
        when(service.languages(userId, 10L)).thenReturn(List.of(new GitLabLanguageResponse("Java", 98.5)));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/languages", 10L)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Java"));
    }

    @Test
    @DisplayName("프로젝트 대시보드 controller_members 조회_페이지 응답을 반환한다")
    void members_success_returnsPageResponse() throws Exception {
        when(service.members(userId, 10L)).thenReturn(new GitLabPageResponse<>(
                List.of(new GitLabMemberResponse(30128L, "11kkh19", "김기호", "https://avatar", null)),
                1, 100, 1L, 1, false
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/members", 10L)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].username").value("11kkh19"));
    }

    @Test
    @DisplayName("프로젝트 대시보드 controller_events 조회_이벤트 페이지를 반환한다")
    void events_success_returnsPageResponse() throws Exception {
        when(service.events(org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.any()))
                .thenReturn(new GitLabPageResponse<>(
                        List.of(new GitLabProjectEventResponse(
                                1L, "pushed to", 15L, "commit", "Dashboard", null,
                                Instant.parse("2026-07-25T10:00:00Z"), null
                        )),
                        1, 20, 1L, 1, false
                ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/events", 10L)
                        .param("action", "pushed")
                        .param("page", "1")
                        .param("size", "20")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].actionName").value("pushed to"));
    }

    @Test
    @DisplayName("프로젝트 대시보드 controller_인증 없이 조회_401을 반환한다")
    void project_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/project", 10L))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("프로젝트 대시보드 controller_잘못된 페이지 파라미터_400을 반환한다")
    void events_invalidPage_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/events", 10L)
                        .param("page", "0")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("프로젝트 대시보드 controller_서비스 접근 거절_403을 반환한다")
    void languages_accessDenied_returnsForbidden() throws Exception {
        when(service.languages(userId, 10L)).thenThrow(new GitLabDashboardAccessException(
                GitLabDashboardAccessException.Reason.NOT_MEMBER
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/languages", 10L)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden());
    }
}
