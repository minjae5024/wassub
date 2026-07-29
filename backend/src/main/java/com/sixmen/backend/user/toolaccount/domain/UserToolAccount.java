package com.sixmen.backend.user.toolaccount.domain;

import com.sixmen.backend.user.domain.User;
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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "user_tool_accounts", uniqueConstraints = {
        @UniqueConstraint(name = "uk_tool_account_external", columnNames = {"provider", "instance_id", "provider_user_id"}),
        @UniqueConstraint(name = "uk_tool_account_user_provider_instance", columnNames = {"user_id", "provider", "instance_id"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserToolAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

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

    @Column
    private String email;

    @Column(name = "avatar_url", columnDefinition = "TEXT")
    private String avatarUrl;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static UserToolAccount create(
            User user,
            ToolProvider provider,
            String instanceId,
            String providerUserId,
            String username,
            String displayName,
            String email,
            String avatarUrl
    ) {
        UserToolAccount account = new UserToolAccount();
        account.userId = user.getId();
        account.provider = provider;
        account.instanceId = instanceId;
        account.providerUserId = providerUserId;
        Instant now = Instant.now();
        account.createdAt = now;
        account.updatedAt = now;
        account.refreshProfile(username, displayName, email, avatarUrl);
        return account;
    }

    public void refreshProfile(String username, String displayName, String email, String avatarUrl) {
        this.username = username;
        this.displayName = displayName;
        this.email = email;
        this.avatarUrl = avatarUrl;
        this.updatedAt = Instant.now();
    }
}
