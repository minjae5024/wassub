package com.sixmen.backend.integration.jira.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Jira 팀(workspace) 연결 상세. <b>provider 전용 정규화 테이블</b>이다.
 *
 * <p>공용 {@code WorkspaceToolConnection}에 Jira 전용 컬럼(회전식 refresh token·cloudId·siteUrl·
 * 동적 웹훅)을 섞으면 다른 provider에겐 늘 NULL인 희소 와이드 테이블이 된다. 그래서 Jira 고유
 * 상태는 이 테이블로 분리하고 {@code workspace_id}로 1:1 매핑한다(사용자 ∈ 1 workspace, 팀 1연결).
 *
 * <p>웹훅 상태는 Jira 계층 전용 enum이므로 여기서는 {@link WebhookStatus}를 그대로 저장한다
 * (공용 엔티티였을 때의 String 우회가 필요 없다).
 */
@Entity
@Getter
@Table(name = "jira_workspace_connections", uniqueConstraints = {
        @UniqueConstraint(name = "uk_jira_workspace_connection_workspace", columnNames = "workspace_id"),
        @UniqueConstraint(name = "uk_jira_workspace_connection_webhook_token", columnNames = "webhook_token")
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JiraWorkspaceConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false, unique = true)
    private Long workspaceId;

    // cloudId/siteUrl은 API base({apiBase}/ex/jira/{cloudId})와 이슈 딥링크 조립에 필요하다.
    @Column(name = "cloud_id", length = 128)
    private String cloudId;

    @Column(name = "site_url", length = 512)
    private String siteUrl;

    // Why: Jira 3LO는 회전식 refresh token을 쓰므로 access token만으로는 갱신할 수 없다.
    @Column(name = "encrypted_access_token", columnDefinition = "TEXT")
    private String encryptedAccessToken;

    @Column(name = "encrypted_refresh_token", columnDefinition = "TEXT")
    private String encryptedRefreshToken;

    @Column(name = "access_token_expires_at")
    private Instant accessTokenExpiresAt;

    // --- 동적 웹훅 ---
    @Column(name = "webhook_token", length = 64, unique = true)
    private String webhookToken;

    @Column(name = "webhook_id", length = 64)
    private String webhookId;

    @Column(name = "webhook_expires_at")
    private Instant webhookExpiresAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "webhook_status", length = 32)
    private WebhookStatus webhookStatus;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public static JiraWorkspaceConnection create(
            Long workspaceId,
            String cloudId,
            String siteUrl,
            String encryptedAccessToken,
            String encryptedRefreshToken,
            Instant accessTokenExpiresAt
    ) {
        JiraWorkspaceConnection connection = new JiraWorkspaceConnection();
        connection.workspaceId = workspaceId;
        connection.cloudId = cloudId;
        connection.siteUrl = siteUrl;
        connection.encryptedAccessToken = encryptedAccessToken;
        connection.encryptedRefreshToken = encryptedRefreshToken;
        connection.accessTokenExpiresAt = accessTokenExpiresAt;
        connection.createdAt = Instant.now();
        return connection;
    }

    /** 회전식 토큰 갱신. refresh가 null이면 기존 값을 유지한다. */
    public void rotateTokens(String encryptedAccessToken, String encryptedRefreshToken, Instant expiresAt) {
        this.encryptedAccessToken = encryptedAccessToken;
        if (encryptedRefreshToken != null) {
            this.encryptedRefreshToken = encryptedRefreshToken;
        }
        this.accessTokenExpiresAt = expiresAt;
    }

    /** 재연동 시 사이트 정보 갱신. */
    public void changeSite(String cloudId, String siteUrl) {
        this.cloudId = cloudId;
        this.siteUrl = siteUrl;
    }

    /** 웹훅 수신 토큰은 연결당 1회 발급하고 유지한다(URL이 바뀌면 재등록 필요). */
    public void assignWebhookTokenIfAbsent(String token) {
        if (this.webhookToken == null) {
            this.webhookToken = token;
        }
    }

    public void changeWebhook(String webhookId, Instant expiresAt, WebhookStatus status) {
        this.webhookId = webhookId;
        this.webhookExpiresAt = expiresAt;
        this.webhookStatus = status;
    }

    /** 만료 임박 여부. Jira 동적 웹훅은 등록 후 30일이면 조용히 끊긴다. */
    public boolean isWebhookExpiring(Instant now, Duration threshold) {
        return webhookExpiresAt != null && !now.plus(threshold).isBefore(webhookExpiresAt);
    }
}
