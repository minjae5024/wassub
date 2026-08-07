package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.exception.SetupTicketInvalidException;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 온보딩/워크스페이스 생성 과정에서 임시 세션 티켓(setupTicket)을 Redis에 보관·검증·소비하는 서비스.
 */
@Service
@RequiredArgsConstructor
public class GitLabSetupAuthorizationService {

    private static final String KEY_PREFIX = "auth:gitlab-setup:";
    private static final Duration TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redis;
    private final OAuthTokenCipher cipher;

    /**
     * 임시 티켓(ticket)을 키로 사용자 ID 및 암호화된 OAuth 토큰을 Redis에 5분간 보관한다.
     *
     * @param ticket               발급된 임시 티켓
     * @param userId               소유 사용자 ID
     * @param encryptedAccessToken 암호화된 OAuth Access Token
     */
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

    /**
     * 전달된 임시 티켓(ticket)을 즉시 만료(삭제) 처리한다.
     *
     * @param ticket 만료시킬 임시 티켓
     */
    public void invalidate(String ticket) {
        redis.delete(keyFor(ticket));
    }

    private String validatedEncryptedAccessToken(Long userId, String ticket) {
        String stored = redis.opsForValue().get(keyFor(ticket));
        if (stored == null) {
            throw new SetupTicketInvalidException();
        }
        int separatorIndex = stored.indexOf(':');
        if (separatorIndex < 0) {
            throw new SetupTicketInvalidException();
        }
        String ownerId = stored.substring(0, separatorIndex);
        if (!ownerId.equals(String.valueOf(userId))) {
            throw new SetupTicketInvalidException();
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
