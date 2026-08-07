package com.sixmen.backend.auth.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;
import com.sixmen.backend.auth.dto.TokenResponse;
import com.sixmen.backend.auth.service.AuthService;
import com.sixmen.backend.auth.service.OAuthLoginCodeService;
import com.sixmen.backend.global.exception.InvalidTokenException;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OAuthExchangeControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;

    @MockitoBean private OAuthLoginCodeService loginCodeService;
    @MockitoBean private AuthService authService;

    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("gitlab-user", "user@example.com"));
        userId = user.getId();
    }

    @Test
    @DisplayName("유효한 code를 소비해 SSAFY AT/RT를 반환한다")
    void exchange_consumesCodeAndReturnsSsafyTokens() throws Exception {
        when(loginCodeService.consume("one-time-code")).thenReturn(userId);
        when(authService.issueTokens(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new TokenResponse("at", "rt", 3600));

        mockMvc.perform(post("/api/auth/oauth/exchange").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"one-time-code\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("at"));
    }

    @Test
    @DisplayName("무효하거나 이미 소비된 code는 401을 반환한다")
    void exchange_invalidCode_returnsUnauthorized() throws Exception {
        when(loginCodeService.consume("bad-code")).thenThrow(new InvalidTokenException());

        mockMvc.perform(post("/api/auth/oauth/exchange").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"bad-code\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("빈 code는 400을 반환한다")
    void exchange_blankCode_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/auth/oauth/exchange").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"\"}"))
                .andExpect(status().isBadRequest());
    }
}
