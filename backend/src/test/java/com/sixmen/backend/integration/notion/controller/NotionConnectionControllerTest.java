package com.sixmen.backend.integration.notion.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.notion.client.NotionBotUser;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeException;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeFailure;
import com.sixmen.backend.integration.notion.domain.NotionConnectionStatus;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.integration.notion.service.NotionConnectionDisconnectException;
import com.sixmen.backend.integration.notion.service.NotionConnectionDisconnectOutcome;
import com.sixmen.backend.integration.notion.service.NotionConnectionDisconnectService;
import com.sixmen.backend.integration.notion.service.NotionConnectionInfo;
import com.sixmen.backend.integration.notion.service.NotionConnectionQueryService;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private WorkspaceRepository workspaceRepository;
    @Autowired private WorkspaceMemberRepository workspaceMemberRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private NotionApiService notionApiService;
    @MockitoBean private NotionConnectionDisconnectService disconnectService;
    @MockitoBean private NotionConnectionQueryService notionConnectionQueryService;

    private Long authenticatedUserId;
    private Long workspaceId;
    private String accessToken;

    /** 운영과 같은 JWT 필터 경로를 사용하도록 DB 사용자의 access token을 매 테스트마다 발급한다. */
    @BeforeEach
    void setUpAuthenticatedUser() {
        User user = userRepository.save(User.create(
                "notion-diagnosis-user",
                "notion-diagnosis-user@example.com"
        ));
        authenticatedUserId = user.getId();
        accessToken = jwtTokenProvider.generateAccessToken(user);
        Workspace workspace = workspaceRepository.save(Workspace.create("A502"));
        workspaceId = workspace.getId();
        workspaceMemberRepository.save(WorkspaceMember.owner(workspace, user));
    }

    /** 미인증 요청은 Controller 도달 전에 401로 거부하고 연결 조회 Service를 호출하지 않아야 한다. */
    @Test
    @DisplayName("미인증 사용자는 Notion 연결 진단 API를 호출할 수 없다")
    void diagnosisWithoutJwtReturnsUnauthorized() throws Exception {
        mockMvc.perform(get(diagnosisPath()))
                .andExpect(status().isUnauthorized());

        verify(notionApiService, never()).retrieveCurrentBot(anyLong());
    }

    @Test
    void connectionWithoutJwtReturnsUnauthorized() throws Exception {
        mockMvc.perform(get(connectionPath()))
                .andExpect(status().isUnauthorized());

        verify(notionConnectionQueryService, never()).getConnection(anyLong());
    }

    @Test
    void connectionWithoutSavedConnectionReturnsDisconnectedResponse() throws Exception {
        when(notionConnectionQueryService.getConnection(workspaceId))
                .thenReturn(NotionConnectionInfo.notConnected());

        mockMvc.perform(get(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.connected").value(false))
                .andExpect(jsonPath("$.data.status").doesNotExist())
                .andExpect(jsonPath("$.data.workspaceId").doesNotExist())
                .andExpect(jsonPath("$.data.workspaceName").doesNotExist())
                .andExpect(jsonPath("$.data.workspaceIcon").doesNotExist())
                .andExpect(jsonPath("$.data.connectedAt").doesNotExist())
                .andExpect(jsonPath("$.data.updatedAt").doesNotExist());

        verify(notionConnectionQueryService).getConnection(workspaceId);
    }

    @Test
    void memberCanReadWorkspaceNotionConnection() throws Exception {
        User memberUser = userRepository.save(User.create(
                "notion-reader",
                "notion-reader@example.com"
        ));
        Workspace workspace = workspaceRepository.findById(workspaceId).orElseThrow();
        workspaceMemberRepository.save(WorkspaceMember.member(workspace, memberUser));
        String memberToken = jwtTokenProvider.generateAccessToken(memberUser);
        when(notionConnectionQueryService.getConnection(workspaceId))
                .thenReturn(NotionConnectionInfo.notConnected());

        mockMvc.perform(get(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.connected").value(false));

        verify(notionConnectionQueryService).getConnection(workspaceId);
    }

    @Test
    void connectionWithActiveConnectionReturnsSafeResponse() throws Exception {
        when(notionConnectionQueryService.getConnection(workspaceId))
                .thenReturn(connectionInfo(NotionConnectionStatus.ACTIVE));

        MvcResult result = mockMvc.perform(get(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.connected").value(true))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.workspaceId").value("workspace-id"))
                .andExpect(jsonPath("$.data.workspaceName").value("Workspace"))
                .andExpect(jsonPath("$.data.workspaceIcon").value("https://example.com/icon.png"))
                .andExpect(jsonPath("$.data.connectedAt").value("2026-07-24T10:00:00Z"))
                .andExpect(jsonPath("$.data.updatedAt").value("2026-07-24T11:00:00Z"))
                .andReturn();

        verify(notionConnectionQueryService).getConnection(workspaceId);
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("accessToken")
                .doesNotContain("refreshToken")
                .doesNotContain("ciphertext")
                .doesNotContain("botId")
                .doesNotContain("notionOwnerId");
    }

    @Test
    void connectionWithReauthenticationRequiredConnectionReturnsStatus() throws Exception {
        when(notionConnectionQueryService.getConnection(workspaceId))
                .thenReturn(connectionInfo(NotionConnectionStatus.REAUTH_REQUIRED));

        mockMvc.perform(get(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.connected").value(true))
                .andExpect(jsonPath("$.data.status").value("REAUTH_REQUIRED"));
    }

    @Test
    void connectionUsesJwtPrincipalInsteadOfUntrustedUserIdInputs() throws Exception {
        when(notionConnectionQueryService.getConnection(workspaceId))
                .thenReturn(NotionConnectionInfo.notConnected());

        mockMvc.perform(get(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .header("X-User-Id", "999999")
                        .queryParam("userId", "999999"))
                .andExpect(status().isOk());

        verify(notionConnectionQueryService).getConnection(workspaceId);
        verify(notionConnectionQueryService, never()).getConnection(999999L);
    }

    /** JWT principal만 Service에 전달하고 다섯 개의 안전한 bot/workspace 필드만 공통 봉투에 반환해야 한다. */
    @Test
    @DisplayName("인증 사용자는 안전한 Notion bot과 workspace 진단 정보를 조회한다")
    void diagnosisWithJwtReturnsSafeApiResponse() throws Exception {
        when(notionApiService.retrieveCurrentBot(workspaceId)).thenReturn(botUser());

        MvcResult result = mockMvc.perform(get(diagnosisPath())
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

        verify(notionApiService).retrieveCurrentBot(workspaceId);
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
        when(notionApiService.retrieveCurrentBot(workspaceId)).thenReturn(botUser());

        mockMvc.perform(get(diagnosisPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .header("X-User-Id", "999999")
                        .queryParam("userId", "999999"))
                .andExpect(status().isOk());

        verify(notionApiService).retrieveCurrentBot(workspaceId);
        verify(notionApiService, never()).retrieveCurrentBot(999999L);
    }

    /**
     * 연결 해제도 기존 JWT 필터를 통과한 사용자만 시도할 수 있어야 하므로, Controller에 도달하기 전 401으로 차단되는지 검증한다.
     */
    @Test
    @DisplayName("미인증 사용자는 Notion 연결 해제 API를 요청할 수 없다")
    void disconnectWithoutJwtReturnsUnauthorized() throws Exception {
        mockMvc.perform(delete(connectionPath()))
                .andExpect(status().isUnauthorized());

        verify(disconnectService, never()).disconnect(anyLong());
    }

    @Test
    void memberCannotDisconnectWorkspaceNotionConnection() throws Exception {
        User memberUser = userRepository.save(User.create(
                "notion-member",
                "notion-member@example.com"
        ));
        Workspace workspace = workspaceRepository.findById(workspaceId).orElseThrow();
        workspaceMemberRepository.save(WorkspaceMember.member(workspace, memberUser));
        String memberToken = jwtTokenProvider.generateAccessToken(memberUser);

        mockMvc.perform(delete(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberToken)))
                .andExpect(status().isForbidden());

        verify(disconnectService, never()).disconnect(workspaceId);
    }

    /**
     * 해제 성공 시 민감한 연결 정보나 token을 응답 본문에 포함하지 않도록 204만 반환한다.
     */
    @Test
    @DisplayName("인증 사용자의 Notion 연결 해제는 본문 없는 204를 반환한다")
    void disconnectWithJwtReturnsNoContent() throws Exception {
        when(disconnectService.disconnect(workspaceId))
                .thenReturn(NotionConnectionDisconnectOutcome.DISCONNECTED);

        MvcResult result = mockMvc.perform(delete(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isNoContent())
                .andReturn();

        verify(disconnectService).disconnect(workspaceId);
        assertThat(result.getResponse().getContentAsString()).isEmpty();
    }

    /**
     * 이미 해제된 상태를 성공으로 멱등 처리해 프론트에서 재시도할 때도 동일한 정리 결과를 받게 한다.
     */
    @Test
    @DisplayName("없는 Notion 연결을 해제해도 본문 없는 204를 반환한다")
    void disconnectWithoutConnectionReturnsNoContent() throws Exception {
        when(disconnectService.disconnect(workspaceId))
                .thenReturn(NotionConnectionDisconnectOutcome.ALREADY_DISCONNECTED);

        MvcResult result = mockMvc.perform(delete(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isNoContent())
                .andReturn();

        verify(disconnectService).disconnect(workspaceId);
        assertThat(result.getResponse().getContentAsString()).isEmpty();
    }

    /**
     * body, query, header의 userId는 조작가능하므로 모두 무시하고, 인증 결과에서 온 principal ID만 Service에 넘겨야 한다.
     */
    @Test
    @DisplayName("외부 userId 입력은 무시하고 JWT 사용자 ID로 Notion 연결을 해제한다")
    void disconnectIgnoresUntrustedUserIdInputs() throws Exception {
        when(disconnectService.disconnect(workspaceId))
                .thenReturn(NotionConnectionDisconnectOutcome.DISCONNECTED);

        mockMvc.perform(delete(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .header("X-User-Id", "999999")
                        .queryParam("userId", "999999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":999999}"))
                .andExpect(status().isNoContent());

        verify(disconnectService).disconnect(workspaceId);
        verify(disconnectService, never()).disconnect(999999L);
    }

    /**
     * Service가 provider 취소를 확신하지 못한 경우는 로컬 연결을 보존한다. 이 API는 failure enum으로만 안전한 HTTP 상태를 결정하고 민감한 provider 응답은 내보내지 않는다.
     * TOKEN_REJECTED는 Service가 멱등성 성공으로 처리하므로 이 핸들러에 도달하지 않지만, 계층 위반으로 도달해도 일관된 502로 매핑한다.
     */
    @ParameterizedTest(name = "{0} revoke 실패는 안전한 {1} 응답으로 매핑된다")
    @MethodSource("revokeFailures")
    void disconnectMapsRevokeFailuresWithoutSensitiveValues(
            NotionTokenRevokeFailure failure,
            int expectedStatus,
            String expectedMessage
    ) throws Exception {
        when(disconnectService.disconnect(workspaceId))
                .thenThrow(new NotionTokenRevokeException(failure));

        MvcResult result = mockMvc.perform(delete(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.message").value(expectedMessage))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body)
                .doesNotContain("access-token-value")
                .doesNotContain("client-secret-value")
                .doesNotContain("provider raw response");
    }

    /** provider 취소 실패를 외부 원문 없이 상태로만 매핑하기 위한 데이터다. */
    private static Stream<Arguments> revokeFailures() {
        return Stream.of(
                Arguments.of(NotionTokenRevokeFailure.CLIENT_AUTHENTICATION_FAILED, 502,
                        "Notion 서비스 응답을 처리할 수 없습니다."),
                Arguments.of(NotionTokenRevokeFailure.RATE_LIMITED, 429,
                        "Notion 요청 한도를 초과했습니다. 잠시 후 다시 시도해 주세요."),
                Arguments.of(NotionTokenRevokeFailure.PROVIDER_UNAVAILABLE, 503,
                        "Notion 서비스에 일시적으로 연결할 수 없습니다."),
                Arguments.of(NotionTokenRevokeFailure.NETWORK_ERROR, 503,
                        "Notion 서비스에 일시적으로 연결할 수 없습니다."),
                Arguments.of(NotionTokenRevokeFailure.UNKNOWN_PROVIDER_ERROR, 502,
                        "Notion 서비스 응답을 처리할 수 없습니다."),
                Arguments.of(NotionTokenRevokeFailure.INVALID_RESPONSE, 502,
                        "Notion 서비스 응답을 처리할 수 없습니다."),
                Arguments.of(NotionTokenRevokeFailure.TOKEN_REJECTED, 502,
                        "Notion 서비스 응답을 처리할 수 없습니다.")
        );
    }

    /**
     * DB 또는 암호화 키가 손상된 경우는 사용자 입력 오류가 아니다. 복호화 원인을 응답으로 내보내지
     * 않고 서버 오류로만 안내해 운영자가 별도 조사할 수 있게 한다.
     */
    @Test
    void disconnectMapsCipherFailureToSafeInternalServerError() throws Exception {
        when(disconnectService.disconnect(workspaceId))
                .thenThrow(new NotionConnectionDisconnectException());

        MvcResult result = mockMvc.perform(delete(connectionPath())
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("Notion 연결 정보를 안전하게 처리할 수 없습니다."))
                .andReturn();

        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("access-cipher", "invalid ciphertext", "access-token");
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

    private String connectionPath() {
        return "/api/workspaces/" + workspaceId + "/integrations/notion/connection";
    }

    private String diagnosisPath() {
        return connectionPath() + "/diagnosis";
    }

    private NotionConnectionInfo connectionInfo(NotionConnectionStatus status) {
        return new NotionConnectionInfo(
                true,
                status,
                "workspace-id",
                "Workspace",
                "https://example.com/icon.png",
                Instant.parse("2026-07-24T10:00:00Z"),
                Instant.parse("2026-07-24T11:00:00Z")
        );
    }
}
