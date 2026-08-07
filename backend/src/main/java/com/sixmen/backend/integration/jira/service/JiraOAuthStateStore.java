package com.sixmen.backend.integration.jira.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * OAuth {@code state} 저장소 (Redis).
 *
 * <p>code-conventions「인증과 외부 연동」에 따라 세션이 아닌 Redis에 둔다. Jira 연동은 Spring
 * Security의 oauth2Login 흐름이 아니라 직접 구현한 3LO 흐름이므로 state 검증도 직접 한다.
 *
 * <p>소비는 {@code GETDEL}로 <b>원자적 1회</b>다. 같은 state로 콜백이 두 번 들어와도 두 번째는
 * 실패한다(재생 공격 방지).
 */
@Component
@RequiredArgsConstructor
public class JiraOAuthStateStore {

    private static final String KEY_PREFIX = "oauth:state:jira:";
    private static final Duration TTL = Duration.ofMinutes(10);
    private static final int STATE_BYTES = 32;

    private final StringRedisTemplate redisTemplate;
    private final SecureRandom random = new SecureRandom();

    /**
     * 새 state를 발급하고 사용자와 묶어 저장한다.
     */
    public String issue(Long userId) {
        byte[] bytes = new byte[STATE_BYTES];
        random.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redisTemplate.opsForValue().set(KEY_PREFIX + state, String.valueOf(userId), TTL);
        return state;
    }

    /**
     * state를 소비하고 묶여 있던 사용자 ID를 돌려준다.
     *
     * @return 유효하지 않거나 이미 소비된 state면 {@code null}
     */
    public Long consume(String state) {
        if (state == null || state.isBlank()) {
            return null;
        }
        String userId = redisTemplate.opsForValue().getAndDelete(KEY_PREFIX + state);
        if (userId == null) {
            return null;
        }
        try {
            return Long.valueOf(userId);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
