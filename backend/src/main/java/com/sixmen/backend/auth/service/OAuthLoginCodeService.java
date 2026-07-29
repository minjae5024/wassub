package com.sixmen.backend.auth.service;

import com.sixmen.backend.global.exception.InvalidTokenException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class OAuthLoginCodeService {

    private static final String KEY_PREFIX = "auth:oauth-login-code:";
    private static final Duration TTL = Duration.ofSeconds(60);
    private static final DefaultRedisScript<String> CONSUME_SCRIPT = new DefaultRedisScript<>(
            "local value = redis.call('GET', KEYS[1])\n"
                    + "if value then redis.call('DEL', KEYS[1]) end\n"
                    + "return value",
            String.class);

    private final StringRedisTemplate redis;

    public String issue(Long userId) {
        byte[] randomBytes = new byte[32];
        new SecureRandom().nextBytes(randomBytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        redis.opsForValue().set(keyFor(code), userId.toString(), TTL);
        return code;
    }

    public Long consume(String code) {
        if (code == null || code.isBlank()) {
            throw new InvalidTokenException();
        }
        String value = redis.execute(CONSUME_SCRIPT, List.of(keyFor(code)));
        if (value == null) {
            throw new InvalidTokenException();
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new InvalidTokenException();
        }
    }

    static String keyFor(String code) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(code.getBytes(StandardCharsets.UTF_8));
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
