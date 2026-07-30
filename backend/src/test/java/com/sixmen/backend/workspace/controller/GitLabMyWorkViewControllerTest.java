package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.service.GitLabMyWorkViewService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkItemResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkReason;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkRoleCountsResponse;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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
class GitLabMyWorkViewControllerTest {

    private static final String PATH = "/api/workspaces/{workspaceId}/gitlab/views/my-work";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private GitLabMyWorkViewService service;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("My Work View User", "my-work-view@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("내 차례 view controller_조회 성공_이유·역할·항목을 반환한다")
    void myWork_success_returnsClassifiedItems() throws Exception {
        when(service.myWork(userId, 10L)).thenReturn(response(
                1,
                new GitLabMyWorkRoleCountsResponse(0, 1),
                List.of(new GitLabMyWorkItemResponse(
                        GitLabMyWorkReason.REVIEW_REQUESTED,
                        79L,
                        "[S15P11A502-141] Jira 위젯 API 추가기능 구현",
                        "https://lab.ssafy.com/mr/79",
                        "feature/S15P11A502-141-Jira",
                        "develop",
                        new GitLabUserResponse(30145L, "minjae5024", "이민재", null),
                        List.of(new GitLabUserResponse(30128L, "11kkh19", "강기호", null)),
                        0,
                        "mergeable",
                        Instant.parse("2026-07-29T06:00:00Z"),
                        Instant.parse("2026-07-29T07:00:00Z")
                ))
        ));

        mockMvc.perform(get(PATH, 10L).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.actionableCount").value(1))
                .andExpect(jsonPath("$.data.roles.authored").value(0))
                .andExpect(jsonPath("$.data.roles.reviewing").value(1))
                .andExpect(jsonPath("$.data.items[0].reason").value("REVIEW_REQUESTED"))
                .andExpect(jsonPath("$.data.items[0].iid").value(79))
                .andExpect(jsonPath("$.data.items[0].webUrl").value("https://lab.ssafy.com/mr/79"))
                .andExpect(jsonPath("$.data.items[0].detailedMergeStatus").value("mergeable"));
    }

    @Test
    @DisplayName("내 차례 view controller_처리할 것이 0건_모든 reason 키를 0으로 내려준다")
    void myWork_emptyResult_stillExposesEveryReasonKey() throws Exception {
        when(service.myWork(userId, 10L)).thenReturn(response(
                0, new GitLabMyWorkRoleCountsResponse(0, 0), List.of()));

        mockMvc.perform(get(PATH, 10L).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.actionableCount").value(0))
                .andExpect(jsonPath("$.data.items").isEmpty())
                .andExpect(jsonPath("$.data.countsByReason.CONFLICT").value(0))
                .andExpect(jsonPath("$.data.countsByReason.REPLY_NEEDED").value(0))
                .andExpect(jsonPath("$.data.countsByReason.REVIEW_REQUESTED").value(0))
                .andExpect(jsonPath("$.data.countsByReason.READY_TO_MERGE").value(0))
                .andExpect(jsonPath("$.data.countsByReason.IN_PROGRESS").value(0));
    }

    @Test
    @DisplayName("내 차례 view controller_access token 없음_401을 반환한다")
    void myWork_withoutAccessToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get(PATH, 10L))
                .andExpect(status().isUnauthorized());
    }

    private GitLabMyWorkResponse response(
            int actionableCount,
            GitLabMyWorkRoleCountsResponse roles,
            List<GitLabMyWorkItemResponse> items
    ) {
        Map<GitLabMyWorkReason, Integer> counts = new EnumMap<>(GitLabMyWorkReason.class);
        for (GitLabMyWorkReason reason : GitLabMyWorkReason.values()) {
            counts.put(reason, 0);
        }
        items.forEach(item -> counts.merge(item.reason(), 1, Integer::sum));
        return new GitLabMyWorkResponse(
                actionableCount, roles, counts, items, items.size(), (long) items.size(), false);
    }
}
