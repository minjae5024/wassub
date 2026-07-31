package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.service.GitLabActivityViewService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityActionCountResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityContributorResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityDailyCountResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityMemberResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityResponse;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import java.time.LocalDate;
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
class GitLabActivityViewControllerTest {

    private static final String PATH = "/api/workspaces/{workspaceId}/gitlab/views/activity";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private GitLabActivityViewService service;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("Activity View User", "activity-view@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("활동 view controller_조회 성공_추이·기여자·팀원을 반환한다")
    void activity_success_returnsTrendContributorsAndMembers() throws Exception {
        when(service.activity(userId, 10L)).thenReturn(new GitLabActivityResponse(
                List.of(new GitLabActivityDailyCountResponse(LocalDate.parse("2026-07-29"), 12)),
                List.of(new GitLabActivityContributorResponse(
                        "dutjddnr0916", "여성욱", "https://avatar/1", 20, 35)),
                List.of(new GitLabActivityActionCountResponse("pushed to", 40)),
                100,
                530L,
                List.of(new GitLabActivityMemberResponse(
                        29958L, "dutjddnr0916", "여성욱", "https://avatar/1", 40, "Maintainer", 20, false)),
                8
        ));

        mockMvc.perform(get(PATH, 10L).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dailyCounts[0].date").value("2026-07-29"))
                .andExpect(jsonPath("$.data.dailyCounts[0].count").value(12))
                .andExpect(jsonPath("$.data.contributors[0].username").value("dutjddnr0916"))
                .andExpect(jsonPath("$.data.contributors[0].pushedCommitCount").value(35))
                .andExpect(jsonPath("$.data.byAction[0].action").value("pushed to"))
                .andExpect(jsonPath("$.data.sampleSize").value(100))
                .andExpect(jsonPath("$.data.totalCount").value(530))
                .andExpect(jsonPath("$.data.members[0].providerUserId").value(29958))
                .andExpect(jsonPath("$.data.members[0].viewer").value(false))
                .andExpect(jsonPath("$.data.botCount").value(8));
    }

    @Test
    @DisplayName("활동 view controller_활동이 없음_빈 목록을 정상으로 반환한다")
    void activity_emptyResult_returnsEmptyLists() throws Exception {
        when(service.activity(userId, 10L)).thenReturn(new GitLabActivityResponse(
                List.of(), List.of(), List.of(), 0, 0L, List.of(), 0));

        mockMvc.perform(get(PATH, 10L).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.contributors").isEmpty())
                .andExpect(jsonPath("$.data.members").isEmpty())
                .andExpect(jsonPath("$.data.sampleSize").value(0));
    }

    @Test
    @DisplayName("활동 view controller_access token 없음_401을 반환한다")
    void activity_withoutAccessToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get(PATH, 10L))
                .andExpect(status().isUnauthorized());
    }
}
