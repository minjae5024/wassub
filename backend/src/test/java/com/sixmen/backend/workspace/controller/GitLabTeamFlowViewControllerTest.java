package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.service.GitLabTeamFlowViewService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabTeamFlowItemResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabTeamFlowResponse;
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
class GitLabTeamFlowViewControllerTest {

    private static final String PATH = "/api/workspaces/{workspaceId}/gitlab/views/merge-requests";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private GitLabTeamFlowViewService service;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("Team Flow View User", "team-flow-view@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("팀 흐름 view controller_조회 성공_상태 분포와 MR 목록을 반환한다")
    void teamFlow_success_returnsStatusDistribution() throws Exception {
        when(service.teamFlow(userId, 10L)).thenReturn(new GitLabTeamFlowResponse(
                5,
                0,
                3,
                1,
                1,
                2,
                20,
                List.of(new GitLabTeamFlowItemResponse(
                        68L,
                        "[S15P11A502-118] Notion 연동",
                        "https://lab.ssafy.com/mr/68",
                        "feature/notion-integration",
                        "develop",
                        new GitLabUserResponse(29958L, "dutjddnr0916", "여성욱", "https://avatar/29958"),
                        List.of(new GitLabUserResponse(30145L, "minjae5024", "이민재", "https://avatar/30145")),
                        2,
                        "mergeable",
                        "8271b6322db4bda9c7268a779ca7a1451d7274bf",
                        Instant.parse("2026-07-25T08:00:00Z"),
                        Instant.parse("2026-07-26T09:00:00Z")
                )),
                5L,
                false
        ));

        mockMvc.perform(get(PATH, 10L).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.openCount").value(5))
                .andExpect(jsonPath("$.data.draftCount").value(0))
                .andExpect(jsonPath("$.data.conflictedCount").value(3))
                .andExpect(jsonPath("$.data.commentedCount").value(1))
                .andExpect(jsonPath("$.data.mergeableCount").value(1))
                .andExpect(jsonPath("$.data.reviewerAssignedCount").value(2))
                .andExpect(jsonPath("$.data.mergeReadyPercentage").value(20))
                .andExpect(jsonPath("$.data.items[0].iid").value(68))
                .andExpect(jsonPath("$.data.items[0].webUrl").value("https://lab.ssafy.com/mr/68"))
                .andExpect(jsonPath("$.data.items[0].sha")
                        .value("8271b6322db4bda9c7268a779ca7a1451d7274bf"))
                .andExpect(jsonPath("$.data.items[0].author.username").value("dutjddnr0916"))
                .andExpect(jsonPath("$.data.truncated").value(false));
    }

    @Test
    @DisplayName("팀 흐름 view controller_열린 MR이 0건_0으로 채운 정상 응답을 반환한다")
    void teamFlow_emptyResult_returnsZeroedResponse() throws Exception {
        when(service.teamFlow(userId, 10L)).thenReturn(new GitLabTeamFlowResponse(
                0, 0, 0, 0, 0, 0, 0, List.of(), 0L, false));

        mockMvc.perform(get(PATH, 10L).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.openCount").value(0))
                .andExpect(jsonPath("$.data.mergeReadyPercentage").value(0))
                .andExpect(jsonPath("$.data.items").isEmpty());
    }

    @Test
    @DisplayName("팀 흐름 view controller_access token 없음_401을 반환한다")
    void teamFlow_withoutAccessToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get(PATH, 10L))
                .andExpect(status().isUnauthorized());
    }
}
