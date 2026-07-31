package com.sixmen.backend.integration.jenkins.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Jenkins 연동 정보. 워크스페이스당 1개이며, API Key는 AES-GCM으로 암호화해 저장한다.
 *
 * <p>OAuth 방식이 아니라 API Key(Basic Auth) 방식이므로 {@code external_oauth_tokens}가 아닌
 * 별도 테이블에 둔다. 토큰 공통 암호화 컴포넌트({@link com.sixmen.backend.integration.oauth.OAuthTokenCipher})는
 * 동일하게 재사용한다.
 */
@Entity
@Table(name = "jenkins_connections")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JenkinsConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 워크스페이스 ID. 워크스페이스당 Jenkins 연동은 1개다. */
    @Column(name = "workspace_id", nullable = false, unique = true)
    private Long workspaceId;

    /** Jenkins base URL (트레일링 슬래시 없음). 예: {@code http://jenkins.example.com:8080} */
    @Column(name = "jenkins_url", nullable = false, length = 512)
    private String jenkinsUrl;

    /** Script Console 및 REST API 호출에 사용하는 Jenkins 사용자 username. */
    @Column(name = "jenkins_username", nullable = false, length = 256)
    private String jenkinsUsername;

    /** {@link com.sixmen.backend.integration.oauth.OAuthTokenCipher}로 암호화된 Jenkins API Key. */
    @Column(name = "encrypted_api_key", nullable = false, columnDefinition = "TEXT")
    private String encryptedApiKey;

    /**
     * Jenkins가 우리 서버의 Webhook 엔드포인트를 호출할 때 발신자 검증에 쓰는 랜덤 토큰.
     * {@code OAuthTokenCipher}로 암호화해 저장한다(ADR-0010 결정 9).
     *
     * <p>수신 URL 경로의 마지막 세그먼트로 전달된다({@code /webhook/{secret}}) — Notification
     * 플러그인이 커스텀 Authorization 헤더를 보낼 수 없어 URL 경로 토큰 방식을 쓴다.
     * 수신 시 이 값을 복호화한 뒤 {@code MessageDigest.isEqual}로 비교해 타이밍 공격을 막는다.
     */
    @Column(name = "webhook_secret", nullable = false, columnDefinition = "TEXT")
    private String webhookSecret;

    /**
     * Jenkins에 등록된 Credential ID.
     * 초기 연동 시 {@code ssafy-dashboard-{workspaceId}} 형태로 생성한다.
     */
    @Column(name = "jenkins_credential_id", length = 128)
    private String jenkinsCredentialId;

    @Enumerated(EnumType.STRING)
    @Column(name = "connection_status", nullable = false, length = 32)
    private JenkinsConnectionStatus connectionStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Builder
    private JenkinsConnection(Long workspaceId, String jenkinsUrl, String jenkinsUsername,
                               String encryptedApiKey, String webhookSecret,
                               String jenkinsCredentialId, JenkinsConnectionStatus connectionStatus) {
        this.workspaceId = workspaceId;
        this.jenkinsUrl = jenkinsUrl;
        this.jenkinsUsername = jenkinsUsername;
        this.encryptedApiKey = encryptedApiKey;
        this.webhookSecret = webhookSecret;
        this.jenkinsCredentialId = jenkinsCredentialId;
        this.connectionStatus = connectionStatus;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    /** 재연동 시 자격증명과 상태를 갱신한다. */
    public void reconnect(String jenkinsUrl, String jenkinsUsername, String encryptedApiKey,
                          String webhookSecret, String jenkinsCredentialId,
                          JenkinsConnectionStatus connectionStatus) {
        this.jenkinsUrl = jenkinsUrl;
        this.jenkinsUsername = jenkinsUsername;
        this.encryptedApiKey = encryptedApiKey;
        this.webhookSecret = webhookSecret;
        this.jenkinsCredentialId = jenkinsCredentialId;
        this.connectionStatus = connectionStatus;
    }

    /** 플러그인 설치 완료 후 상태를 ACTIVE로 전환한다. */
    public void activate() {
        this.connectionStatus = JenkinsConnectionStatus.ACTIVE;
    }

    /** 연동 실패로 표시한다. */
    public void markFailed() {
        this.connectionStatus = JenkinsConnectionStatus.FAILED;
    }

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }
}
