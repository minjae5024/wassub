package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.service.GitLabRepositoryViewService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryBranchResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryLanguageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryProjectResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryStatsResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryViewResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabSettingsCheckKey;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabSettingsCheckResponse;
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
class GitLabRepositoryViewControllerTest {

    private static final String PATH = "/api/workspaces/{workspaceId}/gitlab/views/repository";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private GitLabRepositoryViewService service;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(
                User.create("Repository View User", "repository-view@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("저장소 view controller_조회 성공_프로젝트·브랜치·점검을 반환한다")
    void repository_success_returnsProjectStatsAndChecks() throws Exception {
        when(service.repository(userId, 10L)).thenReturn(new GitLabRepositoryViewResponse(
                project(),
                stats(),
                List.of(new GitLabSettingsCheckResponse(
                        GitLabSettingsCheckKey.MR_TEMPLATE, false, null))
        ));

        mockMvc.perform(get(PATH, 10L).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.project.projectId").value(1373907))
                .andExpect(jsonPath("$.data.project.visibility").value("private"))
                .andExpect(jsonPath("$.data.repository.branchCount").value(11))
                .andExpect(jsonPath("$.data.repository.staleBranchCount").value(1))
                .andExpect(jsonPath("$.data.repository.branches[0].name").value("main"))
                .andExpect(jsonPath("$.data.repository.branches[0].protectedBranch").value(true))
                .andExpect(jsonPath("$.data.repository.languages[0].name").value("Java"))
                .andExpect(jsonPath("$.data.settingsHealth[0].key").value("MR_TEMPLATE"))
                .andExpect(jsonPath("$.data.settingsHealth[0].ok").value(false));
    }

    @Test
    @DisplayName("저장소 view controller_설정 점검 부분 실패_settingsHealth를 null로 내려준다")
    void repository_partialFailure_returnsNullSettingsHealth() throws Exception {
        when(service.repository(userId, 10L)).thenReturn(new GitLabRepositoryViewResponse(
                project(), stats(), null));

        mockMvc.perform(get(PATH, 10L).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settingsHealth").doesNotExist())
                .andExpect(jsonPath("$.data.repository.branchCount").value(11));
    }

    @Test
    @DisplayName("저장소 view controller_access token 없음_401을 반환한다")
    void repository_withoutAccessToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get(PATH, 10L))
                .andExpect(status().isUnauthorized());
    }

    private GitLabRepositoryProjectResponse project() {
        return new GitLabRepositoryProjectResponse(
                1373907L,
                "S15P11A502",
                "s15-webmobile1-sub1/S15P11A502",
                null,
                "main",
                "private",
                false,
                Instant.parse("2026-07-29T00:00:00Z"),
                "https://lab.ssafy.com/s15-webmobile1-sub1/S15P11A502"
        );
    }

    private GitLabRepositoryStatsResponse stats() {
        return new GitLabRepositoryStatsResponse(
                11,
                2,
                3,
                1,
                List.of(new GitLabRepositoryBranchResponse(
                        "main", true, true, false, false, false,
                        Instant.parse("2026-07-29T00:00:00Z"), false,
                        "https://lab.ssafy.com/tree/main")),
                List.of(new GitLabRepositoryLanguageResponse("Java", 63.6)),
                false
        );
    }
}
