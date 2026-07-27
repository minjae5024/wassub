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

import com.sixmen.backend.integration.jira.entity.WebhookStatus;
import com.sixmen.backend.integration.jira.client.JiraWebhookClient;
import com.sixmen.backend.integration.jira.config.JiraProperties;
import com.sixmen.backend.integration.jira.config.JiraProperties.Webhook;
import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.jira.repository.JiraConnectionDetailRepository;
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
 * 웹훅 등록·갱신.
 *
 * <p>웹훅 상태는 Jira 전용이라 {@link JiraConnectionDetail}에 있다. 핵심 성질은
 * <b>실패해도 연동과 대시보드가 계속 동작해야 한다</b>는 것이다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JiraWebhookRegistryTest {

    private static final Long USER_ID = 1L;
    private static final List<String> EVENTS = List.of("jira:issue_created", "jira:issue_updated");

    @Mock
    private JiraWebhookClient webhookClient;
    @Mock
    private JiraTokenService tokenService;
    @Mock
    private JiraConnectionDetailRepository detailRepository;

    private JiraWebhookRegistry registry(Webhook webhook) {
        JiraProperties properties = new JiraProperties(
                "https://auth.atlassian.com", "https://api.atlassian.com", "id", "secret",
                "http://localhost:8080/api/jira/oauth/callback",
                "http://localhost:3000/dashboard", "http://localhost:3000/dashboard?jira=failed",
                "read:jira-work", webhook);
        return new JiraWebhookRegistry(properties, webhookClient, tokenService, detailRepository);
    }

    private JiraConnectionDetail detail(Long ownerId) {
        return JiraConnectionDetail.builder()
                .ownerId(ownerId)
                .cloudId("cloud-1")
                .siteUrl("https://example.atlassian.net")
                .build();
    }

    private void givenDetail(JiraConnectionDetail detail) {
        when(detailRepository.findByOwnerId(detail.getOwnerId())).thenReturn(Optional.of(detail));
        when(tokenService.accessContext(anyLong()))
                .thenReturn(new JiraAccessContext("token", "cloud-1", "https://example.atlassian.net"));
    }

    @Test
    @DisplayName("웹훅이 꺼져 있으면 Jira를 호출하지 않는다")
    void skipsWhenDisabled() {
        registry(new Webhook(false, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        verifyNoInteractions(webhookClient);
        verifyNoInteractions(tokenService);
    }

    @Test
    @DisplayName("공인 주소가 비어 있으면 등록을 건너뛴다 (로컬 개발)")
    void skipsWhenPublicUrlMissing() {
        registry(new Webhook(true, "", EVENTS)).registerFor(USER_ID);

        verifyNoInteractions(webhookClient);
    }

    @Test
    @DisplayName("등록에 성공하면 webhookId와 만료 시각, ACTIVE 상태를 상세에 저장한다")
    void storesWebhookOnSuccess() {
        JiraConnectionDetail detail = detail(USER_ID);
        givenDetail(detail);
        when(webhookClient.register(any(), anyString(), anyList(), anyString())).thenReturn(9001L);

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        assertThat(detail.getWebhookId()).isEqualTo("9001");
        assertThat(detail.getWebhookStatus()).isEqualTo(WebhookStatus.ACTIVE);
        assertThat(detail.getWebhookExpiresAt()).isAfter(Instant.now().plus(Duration.ofDays(29)));
        assertThat(detail.getWebhookToken()).isNotBlank();
    }

    @Test
    @DisplayName("수신 URL에 발급한 토큰이 담긴다")
    void registersWithTokenInUrl() {
        JiraConnectionDetail detail = detail(USER_ID);
        givenDetail(detail);
        when(webhookClient.register(any(), anyString(), anyList(), anyString())).thenReturn(9001L);

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        verify(webhookClient).register(any(),
                eq("https://x.ngrok.io/api/jira/webhooks/" + detail.getWebhookToken()),
                eq(EVENTS), anyString());
    }

    @Test
    @DisplayName("★ 등록에 실패해도 예외를 올리지 않고 FAILED로 기록한다 (연동은 성공 유지)")
    void doesNotThrowWhenRegistrationFails() {
        JiraConnectionDetail detail = detail(USER_ID);
        givenDetail(detail);
        when(webhookClient.register(any(), anyString(), anyList(), anyString())).thenReturn(null);

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).registerFor(USER_ID);

        assertThat(detail.getWebhookStatus()).isEqualTo(WebhookStatus.FAILED);
        assertThat(detail.getWebhookId()).isNull();
    }

    @Test
    @DisplayName("만료가 임박한 웹훅만 갱신한다")
    void refreshesOnlyExpiringWebhooks() {
        JiraConnectionDetail expiring = detail(1L);
        expiring.changeWebhook("1", Instant.now().plus(Duration.ofDays(3)), WebhookStatus.ACTIVE);
        JiraConnectionDetail healthy = detail(2L);
        healthy.changeWebhook("2", Instant.now().plus(Duration.ofDays(25)), WebhookStatus.ACTIVE);

        when(detailRepository.findByWebhookStatus(WebhookStatus.ACTIVE))
                .thenReturn(List.of(expiring, healthy));
        when(tokenService.accessContext(anyLong()))
                .thenReturn(new JiraAccessContext("token", "cloud-1", "https://example.atlassian.net"));
        when(webhookClient.refresh(any(), eq(1L))).thenReturn("2026-08-21T00:00:00.000Z");

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).refreshExpiring();

        verify(webhookClient).refresh(any(), eq(1L));
        verify(webhookClient, never()).refresh(any(), eq(2L));
        assertThat(expiring.getWebhookExpiresAt()).isEqualTo(Instant.parse("2026-08-21T00:00:00Z"));
    }

    @Test
    @DisplayName("갱신에 실패하면 EXPIRED로 표시한다 (조용히 끊긴 상태를 드러낸다)")
    void marksExpiredWhenRefreshFails() {
        JiraConnectionDetail expiring = detail(1L);
        expiring.changeWebhook("1", Instant.now().plus(Duration.ofDays(3)), WebhookStatus.ACTIVE);

        when(detailRepository.findByWebhookStatus(WebhookStatus.ACTIVE)).thenReturn(List.of(expiring));
        when(tokenService.accessContext(anyLong()))
                .thenReturn(new JiraAccessContext("token", "cloud-1", "https://example.atlassian.net"));
        when(webhookClient.refresh(any(), eq(1L))).thenReturn(null);

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).refreshExpiring();

        assertThat(expiring.getWebhookStatus()).isEqualTo(WebhookStatus.EXPIRED);
    }

    @Test
    @DisplayName("한 연동의 갱신 오류가 나머지 연동 처리를 막지 않는다")
    void oneFailureDoesNotStopOthers() {
        JiraConnectionDetail broken = detail(1L);
        broken.changeWebhook("1", Instant.now().plus(Duration.ofDays(3)), WebhookStatus.ACTIVE);
        JiraConnectionDetail healthy = detail(2L);
        healthy.changeWebhook("2", Instant.now().plus(Duration.ofDays(3)), WebhookStatus.ACTIVE);

        when(detailRepository.findByWebhookStatus(WebhookStatus.ACTIVE))
                .thenReturn(List.of(broken, healthy));
        when(tokenService.accessContext(anyLong()))
                .thenThrow(new IllegalStateException("토큰 끊김"))
                .thenReturn(new JiraAccessContext("token", "cloud-1", "https://example.atlassian.net"));
        when(webhookClient.refresh(any(), eq(2L))).thenReturn("2026-08-21T00:00:00.000Z");

        registry(new Webhook(true, "https://x.ngrok.io", EVENTS)).refreshExpiring();

        assertThat(broken.getWebhookStatus()).isEqualTo(WebhookStatus.EXPIRED);
        assertThat(healthy.getWebhookStatus()).isEqualTo(WebhookStatus.ACTIVE);
    }
}
