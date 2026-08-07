package com.sixmen.backend.workspace.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.workspace.dto.WorkspaceLinkRequest;
import com.sixmen.backend.workspace.dto.WorkspaceLinkResponse;
import com.sixmen.backend.workspace.service.WorkspaceLinkService;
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
 * 워크스페이스 링크 컨트롤러 테스트. 인증은 실 User 저장 + 실 JWT 발급 방식
 * ({@code JenkinsConnectionControllerTest}와 동일).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class WorkspaceLinkControllerTest {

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
    private WorkspaceLinkService linkService;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("Link Tester", "link-tester@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("멤버는 링크 목록을 200으로 조회한다")
    void list_success() throws Exception {
        when(linkService.list(eq(userId), eq(WS)))
                .thenReturn(List.of(new WorkspaceLinkResponse(1L, "회의록", "https://a.com", 0)));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/links", WS)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].label").value("회의록"))
                .andExpect(jsonPath("$.data[0].url").value("https://a.com"));
    }

    @Test
    @DisplayName("링크 추가에 성공하면 201을 돌려준다")
    void create_success() throws Exception {
        when(linkService.create(eq(userId), eq(WS), any(WorkspaceLinkRequest.class)))
                .thenReturn(new WorkspaceLinkResponse(1L, "회의록", "https://a.com", 0));

        mockMvc.perform(post("/api/workspaces/{workspaceId}/links", WS)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new WorkspaceLinkRequest("회의록", "https://a.com"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.label").value("회의록"));
    }

    @Test
    @DisplayName("잘못된 URL 형식이면 400으로 거부한다(검증)")
    void create_invalidUrl_isBadRequest() throws Exception {
        mockMvc.perform(post("/api/workspaces/{workspaceId}/links", WS)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new WorkspaceLinkRequest("회의록", "not-a-valid-url"))))
                .andExpect(status().isBadRequest());

        verify(linkService, never()).create(any(), any(), any());
    }

    @Test
    @DisplayName("비멤버가 조회하면 403으로 거부한다")
    void list_whenNotMember_isForbidden() throws Exception {
        when(linkService.list(eq(userId), eq(WS)))
                .thenThrow(new BusinessException(HttpStatus.FORBIDDEN, "Workspace 멤버만 접근할 수 있습니다."));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/links", WS)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("존재하지 않는 링크 삭제는 404로 거부한다")
    void delete_notFound_is404() throws Exception {
        doThrow(new BusinessException(HttpStatus.NOT_FOUND, "링크를 찾을 수 없습니다."))
                .when(linkService).delete(eq(userId), eq(WS), eq(99L));

        mockMvc.perform(delete("/api/workspaces/{workspaceId}/links/{linkId}", WS, 99L)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("JWT 없이 호출하면 401로 거부한다")
    void list_withoutToken_isUnauthorized() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/links", WS))
                .andExpect(status().isUnauthorized());

        verify(linkService, never()).list(any(), any());
    }
}
