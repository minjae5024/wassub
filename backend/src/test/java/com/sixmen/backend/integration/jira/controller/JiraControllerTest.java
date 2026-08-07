package com.sixmen.backend.integration.jira.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.jira.entity.WebhookStatus;
import com.sixmen.backend.integration.jira.dto.JiraConnectionResponse;
import com.sixmen.backend.integration.jira.dto.JiraFailedWebhookResponse;
import com.sixmen.backend.integration.jira.service.JiraConnectionDisconnectService;
import com.sixmen.backend.integration.jira.service.JiraConnectionService;
import com.sixmen.backend.integration.jira.service.JiraOAuthService;
import org.springframework.http.HttpStatus;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import org.springframework.security.test.context.support.WithMockUser;

/**
 * A6 — 컨트롤러 계약.
 *
 * <p>{@code /connection} 응답은 <b>프론트엔드-API-명세서 §3.1과 필드명이 1:1</b>이어야 한다.
 * 한쪽을 바꾸면 다른 쪽도 고쳐야 하므로 여기서 고정한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class JiraControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JiraConnectionService connectionService;
    @MockitoBean
    private JiraConnectionDisconnectService disconnectService;
    @MockitoBean
    private JiraOAuthService oauthService;

    @Test
    @WithMockUser(username = "1")
    @DisplayName("미연동이면 connected=false와 null 필드를 내려준다")
    void returnsDisconnectedState() throws Exception {
        when(connectionService.findConnection(anyLong()))
                .thenReturn(JiraConnectionResponse.disconnected());

        mockMvc.perform(get("/api/jira/connection"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("OK"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.data.connected").value(false))
                // 프론트가 null을 구분해야 하므로 필드가 사라지면 안 된다.
                .andExpect(jsonPath("$.data.connectedAt").value((Object) null))
                .andExpect(jsonPath("$.data.siteUrl").value((Object) null));
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("연동 상태는 connectedAt과 siteUrl을 함께 내려준다")
    void returnsConnectedState() throws Exception {
        when(connectionService.findConnection(anyLong()))
                .thenReturn(new JiraConnectionResponse(
                        true,
                        Instant.parse("2026-07-21T05:00:00Z"),
                        "https://example.atlassian.net"));

        mockMvc.perform(get("/api/jira/connection"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.connected").value(true))
                .andExpect(jsonPath("$.data.connectedAt").value("2026-07-21T05:00:00Z"))
                .andExpect(jsonPath("$.data.siteUrl").value("https://example.atlassian.net"));
    }

    @Test
    @DisplayName("★ 웹훅 점검 API는 인증 없이 열리면 안 된다 (전체 사용자 노출 회귀 방지)")
    void failedWebhooksRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/jira/connection/webhooks/failed"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("웹훅 점검은 본인 것만 조회한다 (userId를 응답에 싣지 않는다)")
    void returnsOwnFailedWebhookOnly() throws Exception {
        when(connectionService.findFailedWebhooks(1L))
                .thenReturn(List.of(new JiraFailedWebhookResponse(
                        "https://example.atlassian.net",
                        "10001",
                        Instant.parse("2026-08-20T05:00:00Z"),
                        WebhookStatus.EXPIRED)));

        mockMvc.perform(get("/api/jira/connection/webhooks/failed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].siteUrl").value("https://example.atlassian.net"))
                .andExpect(jsonPath("$.data[0].webhookStatus").value("EXPIRED"))
                // 남의 사용자 ID가 새어 나가면 안 된다.
                .andExpect(jsonPath("$.data[0].userId").doesNotExist());

        // 전역 조회가 아니라 요청자 본인 ID로 조회해야 한다.
        verify(connectionService).findFailedWebhooks(1L);
    }

    @Test
    @DisplayName("연동 해제는 인증이 필요하다")
    void disconnectRequiresAuthentication() throws Exception {
        mockMvc.perform(delete("/api/jira/connection"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("OWNER가 연동을 해제하면 204를 내려준다")
    void disconnectReturnsNoContent() throws Exception {
        mockMvc.perform(delete("/api/jira/connection"))
                .andExpect(status().isNoContent());

        verify(disconnectService).disconnect(1L);
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("OWNER가 아니면 403을 내려준다")
    void disconnectRejectsNonOwner() throws Exception {
        doThrow(new BusinessException(HttpStatus.FORBIDDEN, "Workspace OWNER만 관리할 수 있습니다."))
                .when(disconnectService).disconnect(1L);

        mockMvc.perform(delete("/api/jira/connection"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("웹훅이 정상이면 빈 목록을 내려준다")
    void returnsEmptyWhenWebhookHealthy() throws Exception {
        when(connectionService.findFailedWebhooks(1L)).thenReturn(List.of());

        mockMvc.perform(get("/api/jira/connection/webhooks/failed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("authorize는 Atlassian 동의 화면 URL을 JSON으로 반환한다")
    void redirectsToConsentScreen() throws Exception {
        when(oauthService.buildAuthorizeUrl(anyLong()))
                .thenReturn("https://auth.atlassian.com/authorize?state=abc");

        mockMvc.perform(get("/api/jira/oauth/authorize"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.authorizeUrl").value("https://auth.atlassian.com/authorize?state=abc"));
    }

    @Test
    @DisplayName("사용자가 동의를 거부하면 실패 URL로 돌려보낸다")
    void redirectsToFailureWhenUserDenies() throws Exception {
        mockMvc.perform(get("/api/jira/oauth/callback").param("error", "access_denied"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("http://localhost:3000/dashboard?jira=failed"));
    }

    @Test
    @DisplayName("code 없이 들어온 콜백도 실패 URL로 돌려보낸다")
    void redirectsToFailureWhenCodeMissing() throws Exception {
        mockMvc.perform(get("/api/jira/oauth/callback").param("state", "abc"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("http://localhost:3000/dashboard?jira=failed"));
    }

    @Test
    @DisplayName("콜백 처리 중 오류가 나도 JSON이 아니라 실패 URL로 돌려보낸다")
    void redirectsToFailureWhenProcessingFails() throws Exception {
        doThrow(new IllegalStateException("boom"))
                .when(oauthService).handleCallback(any(), any());

        mockMvc.perform(get("/api/jira/oauth/callback")
                        .param("code", "code-1")
                        .param("state", "state-1"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("http://localhost:3000/dashboard?jira=failed"));
    }

    @Test
    @DisplayName("연동에 성공하면 프론트 성공 URL로 돌려보낸다")
    void redirectsToSuccess() throws Exception {
        mockMvc.perform(get("/api/jira/oauth/callback")
                        .param("code", "code-1")
                        .param("state", "state-1"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("http://localhost:3000/dashboard"));
    }
}
