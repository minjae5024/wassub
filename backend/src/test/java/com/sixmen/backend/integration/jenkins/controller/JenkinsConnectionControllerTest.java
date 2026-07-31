package com.sixmen.backend.integration.jenkins.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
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
import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.jenkins.dto.JenkinsConnectRequest;
import com.sixmen.backend.integration.jenkins.dto.JenkinsConnectionResponse;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnectionStatus;
import com.sixmen.backend.integration.jenkins.service.JenkinsConnectionService;
import com.sixmen.backend.integration.jenkins.service.JenkinsWebhookService;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.workspace.exception.ToolContextException;
import com.sixmen.backend.workspace.exception.ToolContextException.Reason;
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

/**
 * Jenkins 연동 컨트롤러 테스트.
 *
 * <p>인증은 실제 User를 저장하고 실 JWT를 발급하는 방식으로 처리한다
 * ({@code GitLabProjectDashboardControllerTest}와 동일). {@code @WithMockUser}는 principal이
 * String이라 {@code @AuthenticationPrincipal Long userId}에 주입되지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class JenkinsConnectionControllerTest {

    private static final Long WORKSPACE_ID = 1L;
    private static final String JENKINS_URL = "https://jenkins-1.ssafy.com";
    /** 실제 자격증명을 테스트에 넣지 않는다. */
    private static final String DUMMY_API_KEY = "dummy-jenkins-api-key";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private JenkinsConnectionService connectionService;

    @MockitoBean
    private JenkinsWebhookService webhookService;

    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("Jenkins Owner", "jenkins-owner@example.com"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    private JenkinsConnectRequest request() {
        return new JenkinsConnectRequest(JENKINS_URL, "admin", DUMMY_API_KEY);
    }

    private JenkinsConnectionResponse response() {
        return new JenkinsConnectionResponse(
                true,
                JenkinsConnectionStatus.ACTIVE.name(),
                JENKINS_URL,
                "ssafy-dashboard-1"
        );
    }

    @Test
    @DisplayName("유효한 Jenkins 접속 정보를 전달하면 연동 등록에 성공하고 201 응답을 돌려준다")
    void connect_success() throws Exception {
        when(connectionService.connect(eq(userId), eq(WORKSPACE_ID), any(JenkinsConnectRequest.class), anyString()))
                .thenReturn(response());

        mockMvc.perform(post("/api/workspaces/{workspaceId}/jenkins/connect", WORKSPACE_ID)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.connected").value(true))
                .andExpect(jsonPath("$.data.connectionStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.data.jenkinsUrl").value(JENKINS_URL))
                .andExpect(jsonPath("$.data.jenkinsCredentialId").value("ssafy-dashboard-1"));
    }

    @Test
    @DisplayName("JWT 없이 연동 등록을 시도하면 401로 거부한다")
    void connect_withoutToken_isUnauthorized() throws Exception {
        mockMvc.perform(post("/api/workspaces/{workspaceId}/jenkins/connect", WORKSPACE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request())))
                .andExpect(status().isUnauthorized());

        verify(connectionService, never())
                .connect(any(), any(), any(JenkinsConnectRequest.class), anyString());
    }

    @Test
    @DisplayName("OWNER가 아니면 연동 등록이 403으로 거부된다")
    void connect_whenNotOwner_isForbidden() throws Exception {
        doThrow(new ToolContextException(Reason.NOT_OWNER))
                .when(connectionService)
                .connect(eq(userId), eq(WORKSPACE_ID), any(JenkinsConnectRequest.class), anyString());

        mockMvc.perform(post("/api/workspaces/{workspaceId}/jenkins/connect", WORKSPACE_ID)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("Jenkins 연동 상태 조회가 정상적으로 수행된다")
    void getConnection_success() throws Exception {
        when(connectionService.getConnection(eq(userId), eq(WORKSPACE_ID)))
                .thenReturn(response());

        mockMvc.perform(get("/api/workspaces/{workspaceId}/jenkins/connection", WORKSPACE_ID)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.connected").value(true))
                .andExpect(jsonPath("$.data.jenkinsUrl").value(JENKINS_URL));
    }

    @Test
    @DisplayName("워크스페이스 멤버가 아니면 연동 상태 조회가 403으로 거부된다")
    void getConnection_whenNotMember_isForbidden() throws Exception {
        doThrow(new ToolContextException(Reason.NOT_MEMBER))
                .when(connectionService).getConnection(eq(userId), eq(WORKSPACE_ID));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/jenkins/connection", WORKSPACE_ID)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Jenkins 연동 해제가 정상적으로 수행된다")
    void disconnect_success() throws Exception {
        doNothing().when(connectionService).disconnect(userId, WORKSPACE_ID);

        mockMvc.perform(delete("/api/workspaces/{workspaceId}/jenkins/connect", WORKSPACE_ID)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200));

        verify(connectionService).disconnect(userId, WORKSPACE_ID);
    }

    @Test
    @DisplayName("Jenkins Webhook 수신 요청은 JWT 인증 없이도 동작하며 정상 응답을 반환한다")
    void receiveWebhook_publicAccess_success() throws Exception {
        String token = "test-webhook-secret";
        String payload = "{\"name\":\"build-job\",\"build\":{\"status\":\"SUCCESS\"}}";

        doNothing().when(webhookService).receive(eq(WORKSPACE_ID), eq(token), anyString());

        mockMvc.perform(post("/api/workspaces/{workspaceId}/jenkins/webhook/{token}", WORKSPACE_ID, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200));

        verify(webhookService).receive(eq(WORKSPACE_ID), eq(token), anyString());
    }

    @Test
    @DisplayName("Webhook 경로는 POST만 열려 있어 GET은 인증을 요구한다")
    void receiveWebhook_getMethod_isUnauthorized() throws Exception {
        mockMvc.perform(get("/api/workspaces/{workspaceId}/jenkins/webhook/{token}", WORKSPACE_ID, "any-token"))
                .andExpect(status().isUnauthorized());
    }
}
