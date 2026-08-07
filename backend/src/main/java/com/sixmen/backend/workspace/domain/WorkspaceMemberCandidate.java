package com.sixmen.backend.workspace.domain;

import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "workspace_member_candidates", uniqueConstraints = {
        @UniqueConstraint(name = "uk_workspace_candidate_external",
                columnNames = {"workspace_id", "provider", "provider_user_id"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkspaceMemberCandidate {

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

    @Column(name = "provider_user_id", nullable = false, length = 100)
    private String providerUserId;

    @Column
    private String username;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "avatar_url", columnDefinition = "TEXT")
    private String avatarUrl;

    @Column(name = "gitlab_access_level", nullable = false)
    private int gitLabAccessLevel;

    public static WorkspaceMemberCandidate create(
            Workspace workspace,
            ToolProvider provider,
            String instanceId,
            String providerUserId,
            String username,
            String displayName,
            String avatarUrl,
            int gitLabAccessLevel
    ) {
        WorkspaceMemberCandidate candidate = new WorkspaceMemberCandidate();
        candidate.workspaceId = workspace.getId();
        candidate.provider = provider;
        candidate.instanceId = instanceId;
        candidate.providerUserId = providerUserId;
        candidate.username = username;
        candidate.displayName = displayName;
        candidate.avatarUrl = avatarUrl;
        candidate.gitLabAccessLevel = gitLabAccessLevel;
        return candidate;
    }
}
