package com.sixmen.backend.integration.jira.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Jira 연동의 <b>Jira 전용</b> 상세. 토큰은 {@code external_oauth_tokens}에 저장한다.
 *
 * <p>공통 필드(사용자·provider·토큰·만료)는
 * {@link com.sixmen.backend.integration.oauth.ExternalOAuthToken}에 있고, 여기에는 Jira 고유 정보만 둔다.
 * 동적 웹훅 등록 상태.
 *
 * <p><b>연결 방식</b>: {@code ownerId}(= userId)를 공유 키로 삼아 외부 OAuth 토큰과 암묵적
 * 1:1로 묶는다. Jira 연동은 항상 개인(USER) 단위라(팀 단위 Jira 연동 없음) userId 하나로 유일하게
 * 식별된다. 이는 나머지 Jira 흐름이 전부 userId 중심으로 도는 것과 일치한다.
 */
@Entity
@Getter
@Table(name = "jira_connection_details")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JiraConnectionDetail {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 소유자(= userId). Jira provider의 외부 OAuth 토큰 userId와 같은 값으로 1:1을 이룬다. */
    @Column(name = "owner_id", nullable = false, unique = true)
    private Long ownerId;

    /** Jira Cloud 사이트 식별자. API base는 {@code https://api.atlassian.com/ex/jira/{cloudId}}. */
    @Column(name = "cloud_id", length = 128)
    private String cloudId;

    /** {@code https://xxx.atlassian.net} — 프론트가 이슈 딥링크를 조립하는 데 쓴다. */
    @Column(name = "site_url", length = 512)
    private String siteUrl;

    // --- 동적 웹훅 (3단계) ---

    @Column(name = "webhook_id", length = 64)
    private String webhookId;

    @Column(name = "webhook_expires_at")
    private Instant webhookExpiresAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "webhook_status", length = 32)
    private WebhookStatus webhookStatus;

    /**
     * 수신 URL 경로에 넣는 검증용 토큰.
     *
     * <p>Jira 웹훅에는 서명 헤더가 없어 이 토큰이 유일한 발신자 검증 수단이다. 추측 불가능해야
     * 하며 로그·응답에 남기지 않는다.
     */
    @Column(name = "webhook_token", length = 64, unique = true)
    private String webhookToken;

    @Builder
    private JiraConnectionDetail(Long ownerId, String cloudId, String siteUrl) {
        this.ownerId = ownerId;
        this.cloudId = cloudId;
        this.siteUrl = siteUrl;
    }

    /** 재연동 시 사이트 정보를 갱신한다. */
    public void changeSite(String cloudId, String siteUrl) {
        this.cloudId = cloudId;
        this.siteUrl = siteUrl;
    }

    public void changeWebhook(String webhookId, Instant webhookExpiresAt, WebhookStatus webhookStatus) {
        this.webhookId = webhookId;
        this.webhookExpiresAt = webhookExpiresAt;
        this.webhookStatus = webhookStatus;
    }

    public void changeWebhookStatus(WebhookStatus webhookStatus) {
        this.webhookStatus = webhookStatus;
    }

    /** 웹훅 수신 토큰은 연동당 1회만 발급하고 이후 유지한다(URL이 바뀌면 재등록이 필요해진다). */
    public void assignWebhookTokenIfAbsent(String token) {
        if (this.webhookToken == null) {
            this.webhookToken = token;
        }
    }

    /**
     * 만료가 임박했는지. Jira 동적 웹훅은 등록 후 30일이면 <b>조용히</b> 끊긴다.
     */
    public boolean isWebhookExpiring(Instant now, Duration threshold) {
        return webhookExpiresAt != null && !now.plus(threshold).isBefore(webhookExpiresAt);
    }
}
