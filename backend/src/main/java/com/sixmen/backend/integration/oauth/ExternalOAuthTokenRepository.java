package com.sixmen.backend.integration.oauth;

import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExternalOAuthTokenRepository extends JpaRepository<ExternalOAuthToken, Long> {
    Optional<ExternalOAuthToken> findByUserIdAndProvider(Long userId, String provider);
    Optional<ExternalOAuthToken> findByProviderAndProviderId(String provider, String providerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select token
            from ExternalOAuthToken token
            where token.userId = :userId and token.provider = :provider
            """)
    Optional<ExternalOAuthToken> findByUserIdAndProviderForUpdate(
            @Param("userId") Long userId,
            @Param("provider") String provider);

    long deleteAllByUserId(Long userId);
}
