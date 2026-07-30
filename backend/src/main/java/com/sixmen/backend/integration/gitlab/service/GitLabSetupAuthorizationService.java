package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.global.exception.InvalidTokenException;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GitLabSetupAuthorizationService {

    private static final String KEY_PREFIX = "auth:gitlab-setup:";
    private static final Duration TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redis;
    private final OAuthTokenCipher cipher;

    public void store(String ticket, Long userId, String encryptedAccessToken) {
        redis.opsForValue().set(keyFor(ticket), userId + ":" + encryptedAccessToken, TTL);
    }

    /** 후보 조회처럼 ticket을 계속 써야 하는 호출부용: 복호화된 access token만 반환하고 ticket은 남긴다. */
    public String accessTokenFor(Long userId, String ticket) {
        return cipher.decrypt(validatedEncryptedAccessToken(userId, ticket));
    }

    /** 워크스페이스 생성처럼 ticket을 최종 소비하는 호출부용: 조회 즉시 삭제하고 복호화된 access token을 반환한다. */
    public String consumeAccessToken(Long userId, String ticket) {
        String encryptedAccessToken = validatedEncryptedAccessToken(userId, ticket);
        redis.delete(keyFor(ticket));
        return cipher.decrypt(encryptedAccessToken);
    }

    public void invalidate(String ticket) {
        redis.delete(keyFor(ticket));
    }

    private String validatedEncryptedAccessToken(Long userId, String ticket) {
        String stored = redis.opsForValue().get(keyFor(ticket));
        if (stored == null) {
            throw new InvalidTokenException();
        }
        int separatorIndex = stored.indexOf(':');
        if (separatorIndex < 0) {
            throw new InvalidTokenException();
        }
        String ownerId = stored.substring(0, separatorIndex);
        if (!ownerId.equals(String.valueOf(userId))) {
            throw new InvalidTokenException();
        }
        return stored.substring(separatorIndex + 1);
    }

    static String keyFor(String ticket) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(ticket.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return KEY_PREFIX + hex;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", e);
        }
    }
}
