package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import com.sixmen.backend.integration.gitlab.service.GitLabRepositoryDashboardService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabFileChangeResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabBranchCommitResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabBranchResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitStatsResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitStatusResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabProtectedBranchResponse;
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
class GitLabRepositoryDashboardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private GitLabRepositoryDashboardService service;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("Repository Dashboard User", "repository-dashboard@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("저장소 대시보드 controller_커밋 목록 조회_페이지 응답을 반환한다")
    void commits_success_returnsPageResponse() throws Exception {
        when(service.commits(org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.any()))
                .thenReturn(new GitLabPageResponse<>(
                        List.of(new GitLabCommitResponse(
                                "abc", "abc", "feat", "kim",
                                Instant.parse("2026-07-25T10:00:00Z"),
                                Instant.parse("2026-07-25T10:05:00Z"),
                                "https://lab.ssafy.com/commit/abc"
                        )),
                        1, 20, null, null, false
                ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/commits", 10L)
                        .param("refName", "main")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].sha").value("abc"));
    }

    @Test
    @DisplayName("저장소 대시보드 controller_커밋 상세 조회_상세 DTO를 반환한다")
    void detail_success_returnsCommitDetail() throws Exception {
        when(service.detail(userId, 10L, "abc")).thenReturn(new GitLabCommitDetailResponse(
                "abc", "abc", "feat", "feat: dashboard", "kim", "kim@example.com", "kim", "kim@example.com",
                Instant.parse("2026-07-25T10:00:00Z"), Instant.parse("2026-07-25T10:05:00Z"),
                "https://lab.ssafy.com/commit/abc", new GitLabCommitStatsResponse(10, 2, 12)
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/commits/{sha}", 10L, "abc")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stats.total").value(12));
    }

    @Test
    @DisplayName("저장소 대시보드 controller_diff 조회_파일 변경 목록을 반환한다")
    void diff_success_returnsFileChanges() throws Exception {
        when(service.diff(userId, 10L, "abc")).thenReturn(List.of(
                new GitLabFileChangeResponse("A.java", "A.java", false, false, false, "+x")
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/commits/{sha}/diff", 10L, "abc")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].diff").value("+x"));
    }

    @Test
    @DisplayName("저장소 대시보드 controller_연결 MR 조회_MR 목록을 반환한다")
    void mergeRequests_success_returnsMergeRequestList() throws Exception {
        when(service.mergeRequests(userId, 10L, "abc")).thenReturn(List.of(
                new GitLabMergeRequestResponse(102L, 15L, "Login", "opened", null, "https://lab.ssafy.com/mr/15",
                        "can_be_merged", "feature/login", "develop", List.of(), List.of(), false, 0,
                        Instant.parse("2026-07-25T10:00:00Z"), Instant.parse("2026-07-25T11:00:00Z"),
                        "mergeable", false, true)
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/commits/{sha}/merge-requests", 10L, "abc")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].iid").value(15));
    }

    @Test
    @DisplayName("저장소 대시보드 controller_커밋 상태 조회_페이지 응답을 반환한다")
    void statuses_success_returnsPageResponse() throws Exception {
        when(service.statuses(org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.eq("abc"), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new GitLabPageResponse<>(
                        List.of(new GitLabCommitStatusResponse(
                                1L, "abc", "main", "success", "pipeline", "https://lab.ssafy.com/pipeline",
                                "done", Instant.parse("2026-07-25T10:00:00Z"), null, null, false, null, 44L
                        )),
                        1, 20, 1L, 1, false
                ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/commits/{sha}/statuses", 10L, "abc")
                        .param("page", "1")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].statusId").value(1));
    }

    @Test
    @DisplayName("저장소 대시보드 controller_브랜치 조회_페이지 응답을 반환한다")
    void branches_success_returnsPageResponse() throws Exception {
        when(service.branches(org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.any()))
                .thenReturn(new GitLabPageResponse<>(
                        List.of(new GitLabBranchResponse(
                                "main",
                                new GitLabBranchCommitResponse("abc", "abc", "feat", "kim",
                                        Instant.parse("2026-07-25T10:00:00Z")),
                                false, true, true, true, true, true, "https://lab.ssafy.com/branch/main"
                        )),
                        1, 20, null, null, false
                ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/branches", 10L)
                        .param("search", "main")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].defaultBranch").value(true));
    }

    @Test
    @DisplayName("저장소 대시보드 controller_보호 브랜치 조회_목록을 반환한다")
    void protectedBranches_success_returnsList() throws Exception {
        when(service.protectedBranches(userId, 10L, "main")).thenReturn(List.of(
                new GitLabProtectedBranchResponse("main", List.of(), List.of(), false, false, false)
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/protected-branches", 10L)
                        .param("search", "main")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("main"));
    }

    @Test
    @DisplayName("저장소 대시보드 controller_인증 없이 diff 조회_401을 반환한다")
    void diff_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/commits/{sha}/diff", 10L, "abc"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("저장소 대시보드 controller_잘못된 페이지 크기_400을 반환한다")
    void commits_invalidSize_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/commits", 10L)
                        .param("size", "101")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("저장소 대시보드 controller_리소스 없음_404를 반환한다")
    void detail_notFound_returnsNotFound() throws Exception {
        when(service.detail(userId, 10L, "abc")).thenThrow(new GitLabDashboardApiException(
                GitLabDashboardApiException.Reason.NOT_FOUND
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/commits/{sha}", 10L, "abc")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("저장소 대시보드 controller_GitLab 미연결_409를 반환한다")
    void protectedBranches_notConnected_returnsConflict() throws Exception {
        when(service.protectedBranches(userId, 10L, "main")).thenThrow(new GitLabDashboardAccessException(
                GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED
        ));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/gitlab/protected-branches", 10L)
                        .param("search", "main")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isConflict());
    }
}
