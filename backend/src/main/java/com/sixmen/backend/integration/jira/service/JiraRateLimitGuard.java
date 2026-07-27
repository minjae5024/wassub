package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.cache.CacheStore;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Jira 429(Too Many Requests) 이후의 호출 보류. (위젯-구현-계획 §4.7)
 *
 * <p>429를 받은 뒤에도 같은 속도로 계속 요청하면 제한이 풀리지 않고 오히려 길어진다. 429를 받은
 * 사용자에 대해 Redis에 짧은 <b>보류 키</b>를 심어 두고, 다음 호출은 Jira를 때리기 전에 즉시
 * 막는다. 대시보드는 캐시의 stale 값으로 계속 동작한다.
 *
 * <p><b>보류는 사용자 단위</b>다. Jira의 제한은 연동 계정(토큰) 기준이라 다른 사용자의 호출까지
 * 막을 이유가 없다.
 *
 * <p><b>Redis 장애 시에는 막지 않는다(fail-open).</b> 이 장치는 부하를 줄이는 보호 수단이지
 * 정확성 요건이 아니다. 여기서 fail-closed로 두면 Redis가 흔들릴 때 Jira 위젯 전체가 죽는다.
 * (스케줄러 분산 락이 fail-closed인 것과 반대 방향의 선택이다 — 그쪽은 중복 실행이 더 나쁘다.)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JiraRateLimitGuard {

    private static final String KEY_PREFIX = "jira:hold:";

    /** Retry-After가 없거나 해석되지 않을 때. Atlassian은 보통 초 단위로 보낸다. */
    private static final Duration DEFAULT_HOLD = Duration.ofSeconds(60);
    private static final Duration MIN_HOLD = Duration.ofSeconds(1);

    /**
     * 상한을 둔다. 비정상적으로 큰 Retry-After를 그대로 믿으면 사용자가 몇 시간씩 위젯을 쓰지
     * 못한다. 상한을 넘겨 받으면 여기까지만 보류하고, 그래도 429면 다시 보류된다.
     */
    private static final Duration MAX_HOLD = Duration.ofMinutes(5);

    private final CacheStore cacheStore;

    /** 보류 중이면 true. 이때는 Jira를 호출하지 않는다. */
    public boolean isOnHold(Long userId) {
        try {
            return cacheStore.get(key(userId)) != null;
        } catch (RuntimeException e) {
            log.warn("Jira 호출 보류 여부를 확인하지 못했습니다. 호출을 막지 않습니다. userId={}", userId, e);
            return false;
        }
    }

    /**
     * 429를 받은 사용자를 {@code Retry-After} 만큼 보류한다.
     *
     * @param retryAfterHeader 응답의 {@code Retry-After}. 없으면 {@code null}
     */
    public void hold(Long userId, String retryAfterHeader) {
        Duration ttl = parseRetryAfter(retryAfterHeader);
        try {
            cacheStore.set(key(userId), "1", ttl);
            log.warn("Jira 429 — {}초 동안 호출을 보류합니다. userId={}", ttl.toSeconds(), userId);
        } catch (RuntimeException e) {
            // 보류 설정에 실패해도 호출자에게는 429를 그대로 올린다. 억제만 못 할 뿐이다.
            log.warn("Jira 호출 보류 설정에 실패했습니다. userId={}", userId, e);
        }
    }

    /**
     * {@code Retry-After}는 <b>초</b> 또는 <b>HTTP-date</b> 두 형식이 모두 허용된다(RFC 9110).
     * 어느 쪽으로도 해석되지 않으면 기본값을 쓴다.
     */
    Duration parseRetryAfter(String retryAfterHeader) {
        if (retryAfterHeader == null || retryAfterHeader.isBlank()) {
            return DEFAULT_HOLD;
        }
        String trimmed = retryAfterHeader.trim();

        try {
            return clamp(Duration.ofSeconds(Long.parseLong(trimmed)));
        } catch (NumberFormatException notSeconds) {
            // HTTP-date 형식일 수 있다. 아래에서 다시 시도한다.
        }

        try {
            Instant retryAt = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            return clamp(Duration.between(Instant.now(), retryAt));
        } catch (DateTimeParseException notDate) {
            log.debug("Retry-After를 해석하지 못해 기본값({}초)을 사용합니다: {}", DEFAULT_HOLD.toSeconds(), trimmed);
            return DEFAULT_HOLD;
        }
    }

    /** 과거 시각·음수는 최소값으로, 과도한 값은 상한으로 자른다. */
    private Duration clamp(Duration ttl) {
        if (ttl.compareTo(MIN_HOLD) < 0) {
            return MIN_HOLD;
        }
        if (ttl.compareTo(MAX_HOLD) > 0) {
            return MAX_HOLD;
        }
        return ttl;
    }

    private String key(Long userId) {
        return KEY_PREFIX + userId;
    }
}
