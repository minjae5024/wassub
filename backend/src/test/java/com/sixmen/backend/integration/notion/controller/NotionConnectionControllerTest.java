package com.sixmen.backend.integration.notion.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.notion.client.NotionBotUser;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 인증 기반 Notion 연결 진단 응답과 provider 실패의 안전한 HTTP 매핑을 검증한다. */
@SpringBootTest(properties = {
        "integration.notion.oauth.client-id=test-notion-client-id",
        "integration.notion.oauth.client-secret=test-notion-client-secret",
        "integration.notion.oauth.cookie-encryption-key-base64=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "integration.notion.token-encryption.key-base64=AQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "integration.notion.oauth.cookie-secure=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class NotionConnectionControllerTest {

    private static final String DIAGNOSIS_PATH = "/api/v1/notion/connection/diagnosis";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private NotionApiService notionApiService;

    private Long authenticatedUserId;
    private String accessToken;

    /** 운영과 같은 JWT 필터 경로를 사용하도록 DB 사용자의 access token을 매 테스트마다 발급한다. */
    @BeforeEach
    void setUpAuthenticatedUser() {
        User user = userRepository.save(User.of(
                "notion-diagnosis-user",
                "notion-diagnosis-user@example.com",
                passwordEncoder.encode("password"),
                "USER"
        ));
        authenticatedUserId = user.getId();
        accessToken = jwtTokenProvider.generateAccessToken(user);
    }

    /** 미인증 요청은 Controller 도달 전에 401로 거부하고 연결 조회 Service를 호출하지 않아야 한다. */
    @Test
    @DisplayName("미인증 사용자는 Notion 연결 진단 API를 호출할 수 없다")
    void diagnosisWithoutJwtReturnsUnauthorized() throws Exception {
        mockMvc.perform(get(DIAGNOSIS_PATH))
                .andExpect(status().isUnauthorized());

        verify(notionApiService, never()).retrieveCurrentBot(anyLong());
    }

    /** JWT principal만 Service에 전달하고 다섯 개의 안전한 bot/workspace 필드만 공통 봉투에 반환해야 한다. */
    @Test
    @DisplayName("인증 사용자는 안전한 Notion bot과 workspace 진단 정보를 조회한다")
    void diagnosisWithJwtReturnsSafeApiResponse() throws Exception {
        when(notionApiService.retrieveCurrentBot(authenticatedUserId)).thenReturn(botUser());

        MvcResult result = mockMvc.perform(get(DIAGNOSIS_PATH)
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("OK"))
                .andExpect(jsonPath("$.data.botId").value("bot-id"))
                .andExpect(jsonPath("$.data.botName").value("진단 Bot"))
                .andExpect(jsonPath("$.data.botAvatarUrl").value("https://example.com/bot.png"))
                .andExpect(jsonPath("$.data.workspaceId").value("workspace-id"))
                .andExpect(jsonPath("$.data.workspaceName").value("워크스페이스"))
                .andReturn();

        verify(notionApiService).retrieveCurrentBot(authenticatedUserId);
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("accessToken")
                .doesNotContain("refreshToken")
                .doesNotContain("ciphertext")
                .doesNotContain("clientSecret")
                .doesNotContain("Authorization");
    }

    /** query와 임의 헤더의 userId는 무시하고 검증된 JWT principal ID만 사용해야 한다. */
    @Test
    @DisplayName("임의 userId 입력 대신 JWT 사용자 ID로 Notion 연결을 진단한다")
    void diagnosisIgnoresUntrustedUserIdInputs() throws Exception {
        when(notionApiService.retrieveCurrentBot(authenticatedUserId)).thenReturn(botUser());

        mockMvc.perform(get(DIAGNOSIS_PATH)
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .header("X-User-Id", "999999")
                        .queryParam("userId", "999999"))
                .andExpect(status().isOk());

        verify(notionApiService).retrieveCurrentBot(authenticatedUserId);
        verify(notionApiService, never()).retrieveCurrentBot(999999L);
    }

    /** 응답 DTO 변환은 provider 객체에서 공개 가능한 다섯 필드만 선택해야 한다. */
    @Test
    void responseMapsOnlySafeBotFields() {
        NotionConnectionDiagnosisResponse response = NotionConnectionDiagnosisResponse.from(botUser());

        assertThat(response).isEqualTo(new NotionConnectionDiagnosisResponse(
                "bot-id", "진단 Bot", "https://example.com/bot.png", "workspace-id", "워크스페이스"));
        assertThat(response.toString())
                .doesNotContain("accessToken")
                .doesNotContain("refreshToken")
                .doesNotContain("ciphertext");
    }

    private NotionBotUser botUser() {
        return new NotionBotUser(
                "bot-id",
                "user",
                "bot",
                "진단 Bot",
                "https://example.com/bot.png",
                "workspace-id",
                "워크스페이스"
        );
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
