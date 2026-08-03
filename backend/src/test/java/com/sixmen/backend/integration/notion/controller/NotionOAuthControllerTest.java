package com.sixmen.backend.integration.notion.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.notion.service.NotionOAuthStartService;
import com.sixmen.backend.integration.notion.client.NotionOwnerInfo;
import com.sixmen.backend.integration.notion.client.NotionTokenClient;
import com.sixmen.backend.integration.notion.client.NotionTokenExchangeResult;
import com.sixmen.backend.integration.notion.domain.NotionOAuthAttempt;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieCodec;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieRepository;
import com.sixmen.backend.integration.notion.service.NotionConnectionService;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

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
class NotionOAuthControllerTest {

    private static final String CALLBACK_PATH = "/api/notion/oauth/callback";
    private static final String ALLOWED_RETURN_PATH = "/settings/integrations";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WorkspaceRepository workspaceRepository;

    @Autowired
    private WorkspaceMemberRepository workspaceMemberRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoSpyBean
    private NotionOAuthStartService notionOAuthStartService;

    @MockitoBean
    private NotionTokenClient notionTokenClient;

    @MockitoBean
    private NotionConnectionService notionConnectionService;

    @Autowired
    private NotionOAuthAttemptCookieCodec attemptCookieCodec;

    private Long authenticatedUserId;
    private Long workspaceId;
    private String accessToken;

    /**
     * 각 테스트가 실제 JWT 필터를 통과하도록 DB가 부여한 사용자 ID로 Access Token을 발급한다.
     * 임의 Principal 주입을 피해야 Controller가 운영 환경과 같은 인증 경로를 사용하는지 검증할 수 있다.
     */
    @BeforeEach
    void setUpAuthenticatedUser() {
        User user = userRepository.save(User.create(
                "notion-user",
                "notion-user@example.com"
        ));
        authenticatedUserId = user.getId();
        accessToken = jwtTokenProvider.generateAccessToken(user);
        Workspace workspace = workspaceRepository.save(Workspace.create("A502"));
        workspaceId = workspace.getId();
        workspaceMemberRepository.save(WorkspaceMember.owner(workspace, user));
    }

    /**
     * 검증 상황: Authorization 헤더 없이 보호된 authorize API를 호출한다.
     * 기대 결과: SecurityFilterChain이 Controller 호출 전에 요청을 401로 거부한다.
     */
    @Test
    @DisplayName("미인증 요청은 Notion OAuth 승인 시작 API를 사용할 수 없다")
    void authorize_withoutJwt_returnsUnauthorized() throws Exception {
        mockMvc.perform(post(authorizePath())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(ALLOWED_RETURN_PATH)))
                .andExpect(status().isUnauthorized());

        verify(notionOAuthStartService, never()).start(
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any()
        );
    }

    /**
     * 검증 상황: 유효한 JWT와 허용된 복귀 경로로 OAuth 시작을 요청한다.
     * 기대 결과: 공통 응답 봉투, 승인 URL, 만료 시각과 암호화된 Attempt 쿠키가 반환된다.
     */
    @Test
    @DisplayName("인증 사용자는 Notion OAuth 승인 URL과 Attempt 쿠키를 발급받는다")
    void authorize_withValidJwt_returnsAuthorizationResultAndCookie() throws Exception {
        MvcResult result = mockMvc.perform(post(authorizePath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(ALLOWED_RETURN_PATH)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.authorizationUrl").isNotEmpty())
                .andExpect(jsonPath("$.data.expiresAt").isNotEmpty())
                .andExpect(header().exists(HttpHeaders.SET_COOKIE))
                .andReturn();

        verify(notionOAuthStartService).start(
                org.mockito.ArgumentMatchers.eq(authenticatedUserId),
                org.mockito.ArgumentMatchers.eq(workspaceId),
                org.mockito.ArgumentMatchers.eq(ALLOWED_RETURN_PATH),
                org.mockito.ArgumentMatchers.any()
        );
        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody)
                .doesNotContain("test-notion-client-secret")
                .doesNotContain("accessToken")
                .doesNotContain("refreshToken");
    }

    /**
     * 검증 상황: 공격자가 요청 본문에 다른 userId를 추가한다.
     * 기대 결과: 본문의 값은 사용되지 않고 검증된 JWT의 사용자 ID만 Service에 전달된다.
     */
    @Test
    @DisplayName("요청 본문의 악의적인 userId 대신 JWT 사용자 ID를 사용한다")
    void authorize_withMaliciousUserId_usesJwtUserId() throws Exception {
        String body = objectMapper.writeValueAsString(java.util.Map.of(
                "returnPath", ALLOWED_RETURN_PATH,
                "userId", 999999L
        ));

        mockMvc.perform(post(authorizePath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        verify(notionOAuthStartService).start(
                org.mockito.ArgumentMatchers.eq(authenticatedUserId),
                org.mockito.ArgumentMatchers.eq(workspaceId),
                org.mockito.ArgumentMatchers.eq(ALLOWED_RETURN_PATH),
                org.mockito.ArgumentMatchers.any()
        );
        verify(notionOAuthStartService, never()).start(
                org.mockito.ArgumentMatchers.eq(999999L),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any()
        );
    }

    /**
     * 검증 상황: 설정의 허용 목록과 일치하지 않는 외부 복귀 경로를 요청한다.
     * 기대 결과: 쿠키를 발급하지 않고 입력 오류인 400을 반환한다.
     */
    @Test
    @DisplayName("허용되지 않은 returnPath는 400으로 거부하고 쿠키를 발급하지 않는다")
    void authorize_withDisallowedReturnPath_returnsBadRequestWithoutCookie() throws Exception {
        mockMvc.perform(post(authorizePath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody("https://evil.example/steal")))
                .andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    /** JWT가 없는 Notion redirect도 일회성 쿠키와 state가 일치하면 연결 완료 redirect를 반환해야 한다. */
    @Test
    @DisplayName("Notion callback은 JWT 없이 Attempt 쿠키와 state로 검증한다")
    void callback_withoutJwt_consumesCookieAndRedirects() throws Exception {
        String state = "callback-state";
        NotionOAuthAttempt attempt = new NotionOAuthAttempt(
                state,
                authenticatedUserId,
                workspaceId,
                ALLOWED_RETURN_PATH,
                Instant.now(),
                Instant.now().plusSeconds(300)
        );
        String cookieValue = attemptCookieCodec.encode(attempt);
        NotionTokenExchangeResult tokenResult = new NotionTokenExchangeResult(
                "access-token", "bearer", "refresh-token", "bot", "workspace", null, null,
                new NotionOwnerInfo("user", "owner"), null);
        when(notionTokenClient.exchangeAuthorizationCode("authorization-code")).thenReturn(tokenResult);

        MvcResult result = mockMvc.perform(get(CALLBACK_PATH)
                        .param("code", "authorization-code")
                        .param("state", state)
                        .cookie(new Cookie(NotionOAuthAttemptCookieRepository.COOKIE_NAME, cookieValue)))
                .andExpect(status().isFound())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "http://localhost:3000/settings/integrations?notion=connected"))
                .andExpect(header().exists(HttpHeaders.SET_COOKIE))
                .andReturn();

        verify(notionConnectionService).saveOrUpdate(workspaceId, tokenResult);
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION))
                .doesNotContain("access-token")
                .doesNotContain("refresh-token")
                .doesNotContain("test-notion-client-secret");
    }

    /** 신뢰할 Attempt 쿠키가 없는 callback은 임의 프런트 경로로 redirect하지 않고 400으로 거부해야 한다. */
    @Test
    @DisplayName("Attempt 쿠키가 없는 Notion callback은 400으로 거부한다")
    void callback_withoutAttemptCookie_returnsBadRequest() throws Exception {
        mockMvc.perform(get(CALLBACK_PATH)
                        .param("code", "authorization-code")
                        .param("state", "state"))
                .andExpect(status().isBadRequest());
    }

    private String requestBody(String returnPath) throws Exception {
        return objectMapper.writeValueAsString(java.util.Map.of("returnPath", returnPath));
    }

    private String authorizePath() {
        return "/api/workspaces/" + workspaceId + "/integrations/notion/oauth/authorize";
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
