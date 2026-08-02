package com.sixmen.backend.workspace.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.service.GitLabMergeRequestReviewViewService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabCiStatusResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabDiscussionNoteResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMergeRequestReviewResponse;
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
class GitLabMergeRequestReviewViewControllerTest {

    private static final String PATH = "/api/workspaces/{workspaceId}/gitlab/views/merge-requests/{iid}";
    private static final String SHA = "8271b6322db4bda9c7268a779ca7a1451d7274bf";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private GitLabMergeRequestReviewViewService service;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("MR Review View User", "mr-review-view@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("리뷰 상세 view controller_조회 성공_코멘트와 CI 상태를 반환한다")
    void review_success_returnsDiscussionsAndCiStatuses() throws Exception {
        when(service.review(userId, 10L, 53L, SHA)).thenReturn(new GitLabMergeRequestReviewResponse(
                53L,
                SHA,
                List.of(new GitLabDiscussionNoteResponse(
                        2686001L,
                        new GitLabUserResponse(30145L, "minjae5024", "이민재", "https://avatar/30145"),
                        "예외 처리 로직 추가 부탁드립니다",
                        Instant.parse("2026-07-28T05:08:52Z"),
                        Instant.parse("2026-07-28T05:08:52Z")
                )),
                false,
                List.of(new GitLabCiStatusResponse(
                        "jenkins-build",
                        "success",
                        "http://wassub.example.com:8080/job/project-be/135/display/redirect",
                        "success",
                        Instant.parse("2026-07-24T05:44:33Z"),
                        false
                ))
        ));

        mockMvc.perform(get(PATH, 10L, 53L)
                        .param("sha", SHA)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.iid").value(53))
                .andExpect(jsonPath("$.data.sha").value(SHA))
                .andExpect(jsonPath("$.data.discussions[0].noteId").value(2686001))
                .andExpect(jsonPath("$.data.discussions[0].author.username").value("minjae5024"))
                .andExpect(jsonPath("$.data.discussions[0].body").value("예외 처리 로직 추가 부탁드립니다"))
                .andExpect(jsonPath("$.data.discussionsTruncated").value(false))
                .andExpect(jsonPath("$.data.ciStatuses[0].name").value("jenkins-build"))
                .andExpect(jsonPath("$.data.ciStatuses[0].status").value("success"));
    }

    @Test
    @DisplayName("리뷰 상세 view controller_코멘트와 CI가 없음_빈 배열을 반환한다")
    void review_emptyResult_returnsEmptyArrays() throws Exception {
        when(service.review(userId, 10L, 53L, SHA)).thenReturn(
                new GitLabMergeRequestReviewResponse(53L, SHA, List.of(), false, List.of()));

        mockMvc.perform(get(PATH, 10L, 53L)
                        .param("sha", SHA)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.discussions").isEmpty())
                .andExpect(jsonPath("$.data.ciStatuses").isEmpty());
    }

    @Test
    @DisplayName("리뷰 상세 view controller_sha 누락_400을 반환한다")
    void review_withoutSha_returnsBadRequest() throws Exception {
        mockMvc.perform(get(PATH, 10L, 53L).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("리뷰 상세 view controller_access token 없음_401을 반환한다")
    void review_withoutAccessToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get(PATH, 10L, 53L).param("sha", SHA))
                .andExpect(status().isUnauthorized());
    }
}
