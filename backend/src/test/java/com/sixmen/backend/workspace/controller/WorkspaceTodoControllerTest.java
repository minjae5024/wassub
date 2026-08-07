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
import com.sixmen.backend.workspace.dto.WorkspaceTodoRequest;
import com.sixmen.backend.workspace.dto.WorkspaceTodoResponse;
import com.sixmen.backend.workspace.service.WorkspaceTodoService;
import java.time.LocalDate;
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
 * 팀 공용 To-Do 컨트롤러 테스트. 인증은 실 User 저장 + 실 JWT 발급 방식({@code WorkspaceLinkControllerTest}와 동일).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class WorkspaceTodoControllerTest {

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
    private WorkspaceTodoService todoService;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("Todo Tester", "todo-tester@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("멤버는 할 일 목록을 200으로 조회한다")
    void list_success() throws Exception {
        when(todoService.list(eq(userId), eq(WS)))
                .thenReturn(List.of(new WorkspaceTodoResponse(1L, "PR 리뷰", false, LocalDate.of(2026, 8, 10), 0)));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/todos", WS)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].content").value("PR 리뷰"))
                .andExpect(jsonPath("$.data[0].done").value(false));
    }

    @Test
    @DisplayName("할 일 추가에 성공하면 201을 돌려준다")
    void create_success() throws Exception {
        when(todoService.create(eq(userId), eq(WS), any(WorkspaceTodoRequest.class)))
                .thenReturn(new WorkspaceTodoResponse(1L, "PR 리뷰", false, null, 0));

        mockMvc.perform(post("/api/workspaces/{workspaceId}/todos", WS)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new WorkspaceTodoRequest("PR 리뷰", null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.content").value("PR 리뷰"));
    }

    @Test
    @DisplayName("내용이 비면 400으로 거부한다(검증)")
    void create_blankContent_isBadRequest() throws Exception {
        mockMvc.perform(post("/api/workspaces/{workspaceId}/todos", WS)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new WorkspaceTodoRequest("   ", null))))
                .andExpect(status().isBadRequest());

        verify(todoService, never()).create(any(), any(), any());
    }

    @Test
    @DisplayName("비멤버가 조회하면 403으로 거부한다")
    void list_whenNotMember_isForbidden() throws Exception {
        when(todoService.list(eq(userId), eq(WS)))
                .thenThrow(new BusinessException(HttpStatus.FORBIDDEN, "Workspace 멤버만 접근할 수 있습니다."));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/todos", WS)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("JWT 없이 호출하면 401로 거부한다")
    void list_withoutToken_isUnauthorized() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/todos", WS))
                .andExpect(status().isUnauthorized());

        verify(todoService, never()).list(any(), any());
    }
}
