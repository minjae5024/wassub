package com.sixmen.backend.integration.notion.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** WASSUB Workspace가 공유하는 Notion Workspace 연결과 암호화 token을 보관한다. */
@Entity
@Table(
        name = "notion_connection",
        uniqueConstraints = @UniqueConstraint(name = "uk_notion_connection_service_workspace", columnNames = "service_workspace_id")
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotionConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "service_workspace_id", nullable = false)
    private Long serviceWorkspaceId;

    @Column(name = "workspace_id", nullable = false)
    private String workspaceId;

    @Column(name = "workspace_name")
    private String workspaceName;

    @Column(name = "workspace_icon")
    private String workspaceIcon;

    @Column(name = "bot_id", nullable = false)
    private String botId;

    @Column(name = "notion_owner_id", nullable = false)
    private String notionOwnerId;

    @Column(name = "token_type", nullable = false)
    private String tokenType;

    @Column(name = "access_token_ciphertext", nullable = false, length = 2048)
    private String accessTokenCiphertext;

    @Column(name = "refresh_token_ciphertext", length = 2048)
    private String refreshTokenCiphertext;

    @Column(name = "duplicated_template_id")
    private String duplicatedTemplateId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotionConnectionStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    private NotionConnection(
            Long serviceWorkspaceId,
            String workspaceId,
            String workspaceName,
            String workspaceIcon,
            String botId,
            String notionOwnerId,
            String tokenType,
            String accessTokenCiphertext,
            String refreshTokenCiphertext,
            String duplicatedTemplateId,
            Instant createdAt
    ) {
        this.serviceWorkspaceId = requirePositive(serviceWorkspaceId);
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt은 필수입니다.");
        reconnect(workspaceId, workspaceName, workspaceIcon, botId, notionOwnerId, tokenType,
                accessTokenCiphertext, refreshTokenCiphertext, duplicatedTemplateId, createdAt);
    }

    /** 신규 연결을 활성 상태로 만들며 평문 token을 받는 생성 경로는 제공하지 않는다. */
    public static NotionConnection create(
            Long serviceWorkspaceId,
            String workspaceId,
            String workspaceName,
            String workspaceIcon,
            String botId,
            String notionOwnerId,
            String tokenType,
            String accessTokenCiphertext,
            String refreshTokenCiphertext,
            String duplicatedTemplateId,
            Instant createdAt
    ) {
        return new NotionConnection(serviceWorkspaceId, workspaceId, workspaceName, workspaceIcon, botId,
                notionOwnerId, tokenType, accessTokenCiphertext, refreshTokenCiphertext,
                duplicatedTemplateId, createdAt);
    }

    /** 재연결 시 provider 메타데이터와 새 암호문을 한 번에 교체해 혼합 상태 저장을 막는다. */
    public void reconnect(
            String workspaceId,
            String workspaceName,
            String workspaceIcon,
            String botId,
            String notionOwnerId,
            String tokenType,
            String accessTokenCiphertext,
            String refreshTokenCiphertext,
            String duplicatedTemplateId,
            Instant updatedAt
    ) {
        if (status == NotionConnectionStatus.DISCONNECTING
                || status == NotionConnectionStatus.REVOKED_PENDING_DELETE) {
            throw new IllegalStateException("연결 해제 중에는 재연결할 수 없습니다.");
        }
        this.workspaceId = requireText(workspaceId, "workspaceId");
        this.workspaceName = optionalText(workspaceName, "workspaceName");
        this.workspaceIcon = optionalText(workspaceIcon, "workspaceIcon");
        this.botId = requireText(botId, "botId");
        this.notionOwnerId = requireText(notionOwnerId, "notionOwnerId");
        this.tokenType = requireText(tokenType, "tokenType");
        this.accessTokenCiphertext = requireText(accessTokenCiphertext, "accessTokenCiphertext");
        this.refreshTokenCiphertext = optionalText(refreshTokenCiphertext, "refreshTokenCiphertext");
        this.duplicatedTemplateId = optionalText(duplicatedTemplateId, "duplicatedTemplateId");
        this.status = NotionConnectionStatus.ACTIVE;
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt은 필수입니다.");
    }

    /** refresh가 불가능한 연결의 token 재사용을 차단하되 재연결 진단을 위해 암호문은 유지한다. */
    public void markReauthenticationRequired(Instant updatedAt) {
        this.status = NotionConnectionStatus.REAUTH_REQUIRED;
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt은 필수입니다.");
    }

    public void beginDisconnect(Instant updatedAt) {
        this.status = NotionConnectionStatus.DISCONNECTING;
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt is required");
    }

    public void markRevoked(Instant updatedAt) {
        if (status != NotionConnectionStatus.DISCONNECTING) {
            throw new IllegalStateException("Only a disconnecting connection can be marked revoked");
        }
        this.status = NotionConnectionStatus.REVOKED_PENDING_DELETE;
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt is required");
    }

    public boolean isAvailableForUse() {
        return status == NotionConnectionStatus.ACTIVE;
    }

    /** 외부 호출 전에 현재 연결이 사용자 재승인을 요구하는지 반환한다. */
    public boolean requiresReauthentication() {
        return status == NotionConnectionStatus.REAUTH_REQUIRED;
    }

    /** refresh 성공 시 Workspace 정보는 유지하고 새 token 암호문과 수정 시각만 원자적으로 교체한다. */
    public void applyRefreshedTokens(
            String tokenType,
            String accessTokenCiphertext,
            String refreshTokenCiphertext,
            Instant updatedAt
    ) {
        if (!"bearer".equals(tokenType)) {
            throw new IllegalArgumentException("tokenType은 bearer여야 합니다.");
        }
        this.tokenType = tokenType;
        this.accessTokenCiphertext = requireText(accessTokenCiphertext, "accessTokenCiphertext");
        this.refreshTokenCiphertext = optionalText(refreshTokenCiphertext, "refreshTokenCiphertext");
        this.status = NotionConnectionStatus.ACTIVE;
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt은 필수입니다.");
    }

    /** DB unique 제약 전에 잘못된 내부 사용자 식별자를 도메인 경계에서 거부한다. */
    private static Long requirePositive(Long value) {
        if (value == null || value <= 0) {
            throw new IllegalArgumentException("serviceWorkspaceId는 양수여야 합니다.");
        }
        return value;
    }

    /** provider 필수 메타데이터와 암호문 누락을 저장 전에 거부한다. */
    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }

    /** 선택 필드는 null만 허용하고 공백 문자열은 잘못된 매핑으로 취급한다. */
    private static String optionalText(String value, String fieldName) {
        if (value != null && value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 값이 존재하면 공백일 수 없습니다.");
        }
        return value;
    }
}
