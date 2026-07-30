package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.gitlab.service.GitLabProjectSettingsService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectSettingsResponse;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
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
class GitLabProjectSettingsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private GitLabProjectSettingsService service;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("Settings User", "gitlab-settings@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("프로젝트 설정 controller_조회_설정 DTO를 반환한다")
    void settings_success_returnsSettings() throws Exception {
        when(service.settings(userId, 10L)).thenReturn(new GitLabProjectSettingsResponse(
                1373907L, "main", "https://lab.ssafy.com/s15-webmobile1-sub1/S15P11A502",
                "merge", "default_on", null, true, true, true));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/settings", 10L)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mergeMethod").value("merge"))
                .andExpect(jsonPath("$.data.squashOption").value("default_on"))
                .andExpect(jsonPath("$.data.onlyAllowMergeIfAllDiscussionsAreResolved").value(true))
                .andExpect(jsonPath("$.data.mergeRequestsTemplate").doesNotExist());
    }

    @Test
    @DisplayName("프로젝트 설정 controller_워크스페이스 멤버 아님_403을 반환한다")
    void settings_notMember_returnsForbidden() throws Exception {
        when(service.settings(userId, 10L))
                .thenThrow(new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.NOT_MEMBER));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/settings", 10L)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("프로젝트 설정 controller_토큰 없음_401을 반환한다")
    void settings_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/settings", 10L))
                .andExpect(status().isUnauthorized());
    }
}
