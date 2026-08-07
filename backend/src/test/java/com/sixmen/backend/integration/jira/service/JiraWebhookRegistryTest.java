package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.JiraWebhookClient;
import com.sixmen.backend.integration.jira.client.dto.JiraBoardsResponse;
import com.sixmen.backend.integration.jira.config.JiraProperties;
import com.sixmen.backend.integration.jira.config.JiraProperties.Webhook;
import com.sixmen.backend.integration.jira.entity.JiraWorkspaceConnection;
import com.sixmen.backend.integration.jira.entity.WebhookStatus;
import com.sixmen.backend.integration.jira.repository.JiraWorkspaceConnectionRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 웹훅 등록·갱신 (팀 단위). 웹훅 상태·토큰은 {@link JiraWorkspaceConnection}에 있다.
 *
 * <p>핵심 성질은 <b>실패해도 연동과 대시보드가 계속 동작해야 한다</b>는 것이다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JiraWebhookRegistryTest {

    private static final Long USER_ID = 1L;
    private static final Long WORKSPACE_ID = 5L;
    private static final List<String> EVENTS = List.of("jira:issue_created", "jira:issue_updated");
    private static final JiraAccessContext CONTEXT =
            new JiraAccessContext("token", "cloud-1", "https://example.atlassian.net");

    @Mock
    private JiraWebhookClient webhookClient;
    @Mock
    private JiraApiClient apiClient;
    @Mock
    private JiraWorkspaceConnectionService connectionService;
    @Mock
    private JiraWorkspaceConnectionRepository connectionRepository;

    private JiraWebhookRegistry registry(Webhook webhook) {
        JiraProperties properties = new JiraProperties(
                "https://auth.atlassian.com", "https://api.atlassian.com", "id", "secret",
                "http://localhost:8080/api/jira/oauth/callback",
                "http://localhost:3000/dashboard", "http://localhost:3000/dashboard?jira=failed",
                "read:jira-work", webhook);
        return new JiraWebhookRegistry(properties, webhookClient, apiClient, connectionService,
                connectionRepository);
    }

    private JiraWorkspaceConnection connection(Long workspaceId) {
        return JiraWorkspaceConnection.create(
                workspaceId, "cloud-1", "https://example.atlassian.net",
                "enc:access", "enc:refresh", Instant.now().plus(Duration.ofHours(1)));
    }

    private void givenConnectionForRegister(JiraWorkspaceConnection connection) {
        when(connectionService.resolveWorkspaceId(USER_ID)).thenReturn(WORKSPACE_ID);
        when(connectionRepository.findByWorkspaceId(WORKSPACE_ID))
                .thenReturn(Optional.of(connection));
        when(connectionService.accessContextForWorkspace(anyLong())).thenReturn(CONTEXT);
        // 등록 경로가 JQL을 좁힐 프로젝트 키를 찾도록 보드 하나를 준다 — 없으면 등록을 건너뛴다.
        when(apiClient.boards(USER_ID)).thenReturn(new JiraBoardsResponse(
                0, 50, 1, true,
                List.of(new JiraBoardsResponse.Board(10L, "board", "scrum",
                        new JiraBoardsResponse.Location("Project", "PROJ")))));
    }

    @Test
    @DisplayName("웹훅이 꺼져 있으면 Jira를 호출하지 않는다")
    void skipsWhenDisabled() {
        registry(new Webhook(false, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        verifyNoInteractions(webhookClient);
        verifyNoInteractions(connectionService);
    }

    @Test
    @DisplayName("공인 주소가 비어 있으면 등록을 건너뛴다 (로컬 개발)")
    void skipsWhenPublicUrlMissing() {
        registry(new Webhook(true, "", EVENTS)).registerFor(USER_ID);

        verifyNoInteractions(webhookClient);
    }

    @Test
    @DisplayName("등록에 성공하면 webhookId와 만료 시각, ACTIVE 상태를 연결에 저장한다")
    void storesWebhookOnSuccess() {
        JiraWorkspaceConnection connection = connection(WORKSPACE_ID);
        givenConnectionForRegister(connection);
        when(webhookClient.register(any(), anyString(), anyList(), anyString())).thenReturn(9001L);

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        assertThat(connection.getWebhookId()).isEqualTo("9001");
        assertThat(connection.getWebhookStatus()).isEqualTo(WebhookStatus.ACTIVE);
        assertThat(connection.getWebhookExpiresAt()).isAfter(Instant.now().plus(Duration.ofDays(29)));
        assertThat(connection.getWebhookToken()).isNotBlank();
    }

    @Test
    @DisplayName("수신 URL에 발급한 토큰이 담긴다")
    void registersWithTokenInUrl() {
        JiraWorkspaceConnection connection = connection(WORKSPACE_ID);
        givenConnectionForRegister(connection);
        when(webhookClient.register(any(), anyString(), anyList(), anyString())).thenReturn(9001L);

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        verify(webhookClient).register(any(),
                eq("https://x.ngrok.io/api/jira/webhooks/" + connection.getWebhookToken()),
                eq(EVENTS), anyString());
    }

    @Test
    @DisplayName("★ 등록에 실패해도 예외를 올리지 않고 FAILED로 기록한다 (연동은 성공 유지)")
    void doesNotThrowWhenRegistrationFails() {
        JiraWorkspaceConnection connection = connection(WORKSPACE_ID);
        givenConnectionForRegister(connection);
        when(webhookClient.register(any(), anyString(), anyList(), anyString())).thenReturn(null);

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        assertThat(connection.getWebhookStatus()).isEqualTo(WebhookStatus.FAILED);
        assertThat(connection.getWebhookId()).isNull();
    }

    @Test
    @DisplayName("★ 이미 활성 웹훅이 있으면 재등록하지 않는다 (재연동마다 중복 쌓임 방지)")
    void skipsWhenAlreadyActive() {
        JiraWorkspaceConnection connection = connection(WORKSPACE_ID);
        connection.changeWebhook("9001", Instant.now().plus(Duration.ofDays(20)), WebhookStatus.ACTIVE);
        when(connectionService.resolveWorkspaceId(USER_ID)).thenReturn(WORKSPACE_ID);
        when(connectionRepository.findByWorkspaceId(WORKSPACE_ID))
                .thenReturn(Optional.of(connection));

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        verify(webhookClient, never()).register(any(), anyString(), anyList(), anyString());
        verify(webhookClient, never()).delete(any(), any());
    }

    @Test
    @DisplayName("★ 재등록 전 실패·만료로 남은 옛 웹훅을 먼저 삭제한다 (고아 방지)")
    void deletesStaleWebhookBeforeRegistering() {
        JiraWorkspaceConnection connection = connection(WORKSPACE_ID);
        connection.changeWebhook("5", Instant.now().minus(Duration.ofDays(1)), WebhookStatus.EXPIRED);
        givenConnectionForRegister(connection);
        when(webhookClient.register(any(), anyString(), anyList(), anyString())).thenReturn(9002L);

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        verify(webhookClient).delete(any(), eq(5L));
        verify(webhookClient).register(any(), anyString(), anyList(), anyString());
        assertThat(connection.getWebhookId()).isEqualTo("9002");
    }

    @Test
    @DisplayName("★ 활성이지만 만료 임박이면 (옛 것 삭제 후) 재등록한다 — 조회 기반 갱신")
    void reRegistersWhenActiveButExpiring() {
        JiraWorkspaceConnection connection = connection(WORKSPACE_ID);
        // 만료 3일 남음 = threshold(7일) 이내 → skip하지 않고 재등록한다.
        connection.changeWebhook("5", Instant.now().plus(Duration.ofDays(3)), WebhookStatus.ACTIVE);
        givenConnectionForRegister(connection);
        when(webhookClient.register(any(), anyString(), anyList(), anyString())).thenReturn(9003L);

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        verify(webhookClient).delete(any(), eq(5L));
        verify(webhookClient).register(any(), anyString(), anyList(), anyString());
        assertThat(connection.getWebhookId()).isEqualTo("9003");
    }
}
