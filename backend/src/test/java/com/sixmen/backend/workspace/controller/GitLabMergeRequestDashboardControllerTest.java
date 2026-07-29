package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.gitlab.service.GitLabMergeRequestDashboardService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabFileChangeResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestChangesResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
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
class GitLabMergeRequestDashboardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private GitLabMergeRequestDashboardService service;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("MR Dashboard User", "mr-dashboard@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("MR 대시보드 controller_목록 조회_페이지 응답을 반환한다")
    void list_success_returnsPageResponse() throws Exception {
        when(service.list(org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.any()))
                .thenReturn(new GitLabPageResponse<>(
                        List.of(new GitLabMergeRequestResponse(102L, 15L, "Login", "opened", null,
                                "https://lab.ssafy.com/mr/15", "cannot_be_merged", "feature/login", "develop",
                                List.of(), List.of(), false, 7,
                                Instant.parse("2026-07-25T10:00:00Z"), Instant.parse("2026-07-25T11:00:00Z"),
                                "conflict", true, true)),
                        1, 20, 1L, 1, false
                ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/merge-requests", 10L)
                        .param("state", "opened")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].iid").value(15))
                .andExpect(jsonPath("$.data.content[0].mergeStatus").value("cannot_be_merged"))
                .andExpect(jsonPath("$.data.content[0].targetBranch").value("develop"))
                .andExpect(jsonPath("$.data.content[0].userNotesCount").value(7))
                .andExpect(jsonPath("$.data.content[0].detailedMergeStatus").value("conflict"))
                .andExpect(jsonPath("$.data.content[0].hasConflicts").value(true));
    }

    @Test
    @DisplayName("MR 대시보드 controller_상세 조회_상세 DTO를 반환한다")
    void detail_success_returnsDetailResponse() throws Exception {
        when(service.detail(userId, 10L, 15L)).thenReturn(new GitLabMergeRequestDetailResponse(
                102L, 15L, "Login", "opened", null, "https://lab.ssafy.com/mr/15", "can_be_merged",
                "feature/login", "main", List.of(), List.of(), false, 0,
                Instant.parse("2026-07-25T10:00:00Z"), Instant.parse("2026-07-25T11:00:00Z"), null,
                "mergeable", false, true
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/merge-requests/{iid}", 10L, 15L)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mergeStatus").value("can_be_merged"));
    }

    @Test
    @DisplayName("MR 대시보드 controller_changes 조회_변경 파일 DTO를 반환한다")
    void changes_success_returnsChangeResponse() throws Exception {
        when(service.changes(userId, 10L, 15L)).thenReturn(new GitLabMergeRequestChangesResponse(
                102L, 15L, List.of(new GitLabFileChangeResponse("A.java", "A.java", false, false, false, "+x"))
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/merge-requests/{iid}/changes", 10L, 15L)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.changes[0].diff").value("+x"));
    }

    @Test
    @DisplayName("MR 대시보드 controller_인증 없이 상세 조회_401을 반환한다")
    void detail_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/merge-requests/{iid}", 10L, 15L))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("MR 대시보드 controller_잘못된 iid 타입_400을 반환한다")
    void detail_invalidIid_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/merge-requests/{iid}", 10L, "abc")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("MR 대시보드 controller_재인증 필요_409를 반환한다")
    void changes_reauthRequired_returnsConflict() throws Exception {
        when(service.changes(userId, 10L, 15L)).thenThrow(new GitLabDashboardAccessException(
                GitLabDashboardAccessException.Reason.REAUTH_REQUIRED
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/merge-requests/{iid}/changes", 10L, 15L)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isConflict());
    }
}
