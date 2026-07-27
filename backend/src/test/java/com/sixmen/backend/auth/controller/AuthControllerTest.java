package com.sixmen.backend.auth.controller;

import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;
import com.sixmen.backend.auth.dto.LoginRequest;
import com.sixmen.backend.auth.dto.RefreshRequest;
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
import org.springframework.security.crypto.password.PasswordEncoder;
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
    @Autowired private PasswordEncoder passwordEncoder;

    @MockitoBean private StringRedisTemplate redis;
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);

    @BeforeEach
    void setUp() {
        userRepository.save(User.of("Test User", "user@example.com", passwordEncoder.encode("raw-pw"), "USER"));
        when(redis.opsForValue()).thenReturn(valueOps);
    }

    @Test
    @DisplayName("로그인 성공 시 200과 함께 AT/RT를 반환한다")
    void login_returnsTokens() throws Exception {
        LoginRequest request = new LoginRequest("user@example.com", "raw-pw");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken", notNullValue()))
                .andExpect(jsonPath("$.data.refreshToken", notNullValue()))
                .andExpect(jsonPath("$.data.expiresIn").value(3600));
    }

    @Test
    @DisplayName("비밀번호가 틀리면 401을 반환한다")
    void login_wrongPassword_returns401() throws Exception {
        LoginRequest request = new LoginRequest("user@example.com", "wrong");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("유효한 RT로 재발급 요청 시 새로운 AT를 반환한다")
    void refresh_validToken_returnsNewAccessToken() throws Exception {
        // 먼저 로그인해서 RT 확보
        String loginResponse = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest("user@example.com", "raw-pw"))))
                .andReturn().getResponse().getContentAsString();
        String refreshToken = objectMapper.readTree(loginResponse)
                .at("/data/refreshToken").asText();
        Long userId = userRepository.findByEmail("user@example.com").orElseThrow().getId();
        when(valueOps.get(AuthService.REFRESH_KEY_PREFIX + userId)).thenReturn(refreshToken);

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

    @Test
    @DisplayName("이름이 없으면 400을 반환한다")
    void signup_missingName_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"new@example.com","password":"Test1234!","passwordConfirm":"Test1234!","terms":true}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("유효하지 않은 비밀번호면 400을 반환한다")
    void signup_invalidPassword_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"New User","email":"new@example.com","password":"password","passwordConfirm":"password","terms":true}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("비밀번호와 비밀번호 확인이 일치하지 않으면 400을 반환한다")
    void signup_mismatchedPassword_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"New User","email":"new@example.com","password":"Test1234!","passwordConfirm":"Test1234?","terms":true}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("약관에 동의하지 않으면 400을 반환한다")
    void signup_termsNotAgreed_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"New User","email":"new@example.com","password":"Test1234!","passwordConfirm":"Test1234!","terms":false}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("이미 가입된 이메일이면 409를 반환한다")
    void signup_duplicateEmail_returns409() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"New User","email":"user@example.com","password":"Test1234!","passwordConfirm":"Test1234!","terms":true}
                                """))
                .andExpect(status().isConflict());
    }
}
