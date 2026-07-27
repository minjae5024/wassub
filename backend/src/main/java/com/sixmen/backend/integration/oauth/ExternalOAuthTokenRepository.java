package com.sixmen.backend.integration.oauth;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExternalOAuthTokenRepository extends JpaRepository<ExternalOAuthToken, Long> {
    Optional<ExternalOAuthToken> findByUserIdAndProvider(Long userId, String provider);
    Optional<ExternalOAuthToken> findByProviderAndProviderId(String provider, String providerId);
    long deleteAllByUserId(Long userId);
}
