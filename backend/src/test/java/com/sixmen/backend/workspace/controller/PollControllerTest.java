package com.sixmen.backend.workspace.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.workspace.dto.PollCreateRequest;
import com.sixmen.backend.workspace.dto.PollDetailResponse;
import com.sixmen.backend.workspace.dto.PollListResponse;
import com.sixmen.backend.workspace.dto.PollSummaryResponse;
import com.sixmen.backend.workspace.dto.PollVoteRequest;
import com.sixmen.backend.workspace.service.PollService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 팀 투표 컨트롤러 테스트. 인증은 실 User 저장 + 실 JWT 발급 방식({@code WorkspaceLinkControllerTest}와 동일).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PollControllerTest {

    private static final Long WS = 1L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private PollService pollService;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("Poll Tester", "poll-tester@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    private PollDetailResponse detail() {
        return new PollDetailResponse(1L, "회식 메뉴", false, false,
                Instant.now().plusSeconds(3600), false, userId, List.of(), List.of());
    }

    @Test
    @DisplayName("멤버는 투표 목록을 200으로 조회한다")
    void list_success() throws Exception {
        when(pollService.list(eq(userId), eq(WS))).thenReturn(new PollListResponse(
                List.of(),
                List.of(new PollSummaryResponse(1L, "회식 메뉴", false, false,
                        Instant.now().plusSeconds(3600), false, 3L, true))));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/polls", WS)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ongoing[0].title").value("회식 메뉴"))
                .andExpect(jsonPath("$.data.ongoing[0].myVoted").value(true));
    }

    @Test
    @DisplayName("투표 생성에 성공하면 201을 돌려준다")
    void create_success() throws Exception {
        when(pollService.create(eq(userId), eq(WS), any(PollCreateRequest.class))).thenReturn(detail());

        mockMvc.perform(post("/api/workspaces/{workspaceId}/polls", WS)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PollCreateRequest(
                                "회식 메뉴", List.of("고기", "회"), false, false,
                                Instant.now().plusSeconds(3600)))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.title").value("회식 메뉴"));
    }

    @Test
    @DisplayName("선택 항목이 1개뿐이면 400으로 거부한다(검증)")
    void create_tooFewOptions_isBadRequest() throws Exception {
        mockMvc.perform(post("/api/workspaces/{workspaceId}/polls", WS)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PollCreateRequest(
                                "회식 메뉴", List.of("고기"), false, false,
                                Instant.now().plusSeconds(3600)))))
                .andExpect(status().isBadRequest());

        verify(pollService, never()).create(any(), any(), any());
    }

    @Test
    @DisplayName("종료된 투표에 투표하면 409로 거부한다")
    void vote_closed_isConflict() throws Exception {
        when(pollService.vote(eq(userId), eq(WS), eq(1L), any(PollVoteRequest.class)))
                .thenThrow(new BusinessException(HttpStatus.CONFLICT, "종료된 투표입니다."));

        mockMvc.perform(post("/api/workspaces/{workspaceId}/polls/{pollId}/votes", WS, 1L)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PollVoteRequest(List.of(10L)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("비멤버가 조회하면 403으로 거부한다")
    void list_whenNotMember_isForbidden() throws Exception {
        when(pollService.list(eq(userId), eq(WS)))
                .thenThrow(new BusinessException(HttpStatus.FORBIDDEN, "Workspace 멤버만 접근할 수 있습니다."));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/polls", WS)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("JWT 없이 호출하면 401로 거부한다")
    void list_withoutToken_isUnauthorized() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/polls", WS))
                .andExpect(status().isUnauthorized());

        verify(pollService, never()).list(any(), any());
    }
}
