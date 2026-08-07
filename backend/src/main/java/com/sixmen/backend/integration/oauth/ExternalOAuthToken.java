package com.sixmen.backend.integration.oauth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "external_oauth_tokens", uniqueConstraints = {
        @UniqueConstraint(name = "uq_external_oauth_user_provider", columnNames = {"user_id", "provider"}),
        @UniqueConstraint(name = "uq_external_oauth_provider_account", columnNames = {"provider", "provider_id"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExternalOAuthToken {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "user_id", nullable = false) private Long userId;
    @Column(nullable = false, length = 50) private String provider;
    @Column(name = "provider_id", length = 255) private String providerId;
    @Column(name = "encrypted_access_token", nullable = false, columnDefinition = "TEXT") private String encryptedAccessToken;
    @Column(name = "encrypted_refresh_token", nullable = false, columnDefinition = "TEXT") private String encryptedRefreshToken;
    @Column(name = "token_type", nullable = false, length = 50) private String tokenType;
    @Column(nullable = false, length = 500) private String scope;
    @Column(name = "expires_at", nullable = false) private Instant expiresAt;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    public static ExternalOAuthToken of(Long userId, String provider, String providerId, String access, String refresh,
                                        String tokenType, String scope, Instant expiresAt) {
        ExternalOAuthToken token = new ExternalOAuthToken();
        token.userId = userId; token.provider = provider; token.providerId = providerId;
        token.encryptedAccessToken = access; token.encryptedRefreshToken = refresh;
        token.tokenType = tokenType; token.scope = scope; token.expiresAt = expiresAt;
        token.createdAt = Instant.now(); token.updatedAt = token.createdAt;
        return token;
    }

    public void rotate(String providerId, String access, String refresh, String tokenType, String scope, Instant expiresAt) {
        this.providerId = providerId;
        this.encryptedAccessToken = access;
        if (refresh != null) {
            this.encryptedRefreshToken = refresh;
        }
        this.tokenType = tokenType; this.scope = scope; this.expiresAt = expiresAt;
        this.updatedAt = Instant.now();
    }

    public boolean isAccessTokenExpiring(Instant now, Duration leeway) {
        return expiresAt == null || !now.plus(leeway).isBefore(expiresAt);
    }

    @PreUpdate void touch() { updatedAt = Instant.now(); }
}
