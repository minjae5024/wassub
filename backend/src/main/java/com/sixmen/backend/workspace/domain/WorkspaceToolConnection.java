package com.sixmen.backend.workspace.domain;

import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "workspace_tool_connections", uniqueConstraints = {
        @UniqueConstraint(name = "uk_workspace_tool_connection_project",
                columnNames = {"provider", "instance_id", "external_project_id"})
}, indexes = {
        // Why: findByWorkspaceIdAndProvider 는 모든 GitLab 대시보드 API 가 매 요청 실행한다.
        // 유니크 제약은 provider 로 시작해 workspace_id 조회에 쓰이지 못하고 전체 스캔이 된다.
        @Index(name = "idx_workspace_tool_connection_workspace_provider",
                columnList = "workspace_id, provider")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkspaceToolConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ToolProvider provider;

    @Column(name = "instance_id", nullable = false, length = 120)
    private String instanceId;

    // Why: provider별로 연결 대상의 단위가 다르다(GitLab 프로젝트 / Jira 보드 / Notion DB /
    // MM 채널). external_project_id가 무엇의 ID인지 이 컬럼과 함께 봐야 정해진다.
    @Enumerated(EnumType.STRING)
    @Column(name = "resource_type", nullable = false, length = 30)
    private ToolResourceType resourceType;

    @Column(name = "external_project_id", nullable = false, length = 100)
    private String externalProjectId;

    @Column(name = "namespace_id")
    private String namespaceId;

    @Column(name = "namespace_path")
    private String namespacePath;

    @Column(name = "project_name")
    private String projectName;

    @Column(name = "access_token_id")
    private Long accessTokenId;

    @Column(name = "encrypted_access_token", columnDefinition = "TEXT")
    private String encryptedAccessToken;

    @Column(name = "access_token_expires_at")
    private Instant accessTokenExpiresAt;

    @Column(name = "gitlab_webhook_id")
    private Long gitlabWebhookId;

    @Column(name = "gitlab_webhook_callback_base_url", length = 2048)
    private String gitlabWebhookCallbackBaseUrl;

    @Column(name = "encrypted_gitlab_webhook_secret", columnDefinition = "TEXT")
    private String encryptedGitlabWebhookSecret;

    public static WorkspaceToolConnection gitLab(
            Workspace workspace,
            String instanceId,
            long projectId,
            String namespaceId,
            String namespacePath,
            String projectName,
            Long accessTokenId,
            String encryptedAccessToken,
            Instant accessTokenExpiresAt
    ) {
        WorkspaceToolConnection connection = new WorkspaceToolConnection();
        connection.workspaceId = workspace.getId();
        connection.provider = ToolProvider.GITLAB;
        connection.instanceId = instanceId;
        connection.resourceType = ToolResourceType.PROJECT;
        connection.externalProjectId = Long.toString(projectId);
        connection.namespaceId = namespaceId;
        connection.namespacePath = namespacePath;
        connection.projectName = projectName;
        connection.accessTokenId = accessTokenId;
        connection.encryptedAccessToken = encryptedAccessToken;
        connection.accessTokenExpiresAt = accessTokenExpiresAt;
        return connection;
    }

    public void rotateAccessToken(long newAccessTokenId, String encryptedAccessToken, Instant expiresAt) {
        this.accessTokenId = newAccessTokenId;
        this.encryptedAccessToken = encryptedAccessToken;
        this.accessTokenExpiresAt = expiresAt;
    }

    public boolean isAccessTokenExpired(Instant now) {
        return accessTokenExpiresAt != null && now.isAfter(accessTokenExpiresAt);
    }

    public void configureGitLabWebhook(Long hookId, String callbackBaseUrl, String encryptedSecret) {
        this.gitlabWebhookId = hookId;
        this.gitlabWebhookCallbackBaseUrl = callbackBaseUrl;
        this.encryptedGitlabWebhookSecret = encryptedSecret;
    }

    public void clearGitLabWebhook() {
        configureGitLabWebhook(null, null, null);
    }

    public boolean hasGitLabWebhook() {
        return encryptedGitlabWebhookSecret != null;
    }
}
