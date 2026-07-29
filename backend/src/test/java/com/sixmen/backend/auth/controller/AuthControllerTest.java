package com.sixmen.backend.auth.controller;

import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;
import com.sixmen.backend.auth.dto.RefreshRequest;
import com.sixmen.backend.auth.dto.TokenResponse;
import com.sixmen.backend.auth.service.AuthService;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private AuthService authService;

    @MockitoBean private StringRedisTemplate redis;
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);

    private Long userId;
    private String refreshToken;

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(valueOps);

        User user = userRepository.save(User.create("Test User", "user@example.com"));
        userId = user.getId();

        TokenResponse tokens = authService.issueTokens(user);
        refreshToken = tokens.refreshToken();
        when(valueOps.get(AuthService.REFRESH_KEY_PREFIX + userId)).thenReturn(refreshToken);
    }

    @Test
    @DisplayName("login과 signup 경로는 더 이상 매핑되지 않는다")
    void passwordLoginAndSignupPathsAreNotMapped() throws Exception {
        // PUBLIC_PATHS에서 제외되어 SecurityFilterChain이 컨트롤러 도달 전에 401로 거부한다.
        mockMvc.perform(post("/api/auth/login")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/signup")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("유효한 RT로 재발급 요청 시 새로운 AT를 반환한다")
    void refresh_validToken_returnsNewAccessToken() throws Exception {
        RefreshRequest request = new RefreshRequest(refreshToken);

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken", notNullValue()));
    }

    @Test
    @DisplayName("AT 없이 로그아웃을 호출하면 401을 반환한다")
    void logout_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isUnauthorized());
    }
}
