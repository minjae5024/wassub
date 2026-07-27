package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.jira.cache.CacheStore;
import com.sixmen.backend.integration.jira.cache.FakeCacheStore;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 429 이후 호출 보류.
 *
 * <p>핵심은 <b>보류가 실제로 걸리고 TTL이 지나면 풀린다</b>는 것과, Retry-After를 믿되
 * <b>그대로 믿지는 않는다</b>(음수·과대값을 자른다)는 것이다.
 */
class JiraRateLimitGuardTest {

    private static final Long USER_ID = 1L;

    private FakeCacheStore cacheStore;
    private JiraRateLimitGuard guard;

    @BeforeEach
    void setUp() {
        cacheStore = new FakeCacheStore();
        guard = new JiraRateLimitGuard(cacheStore);
    }

    @Test
    @DisplayName("보류 전에는 호출을 막지 않는다")
    void notOnHoldInitially() {
        assertThat(guard.isOnHold(USER_ID)).isFalse();
    }

    @Test
    @DisplayName("429를 받으면 Retry-After 초만큼 보류하고, 지나면 풀린다")
    void holdsForRetryAfterSecondsThenExpires() {
        guard.hold(USER_ID, "30");

        assertThat(guard.isOnHold(USER_ID)).isTrue();

        cacheStore.advance(Duration.ofSeconds(29));
        assertThat(guard.isOnHold(USER_ID)).isTrue();

        cacheStore.advance(Duration.ofSeconds(2));
        assertThat(guard.isOnHold(USER_ID)).isFalse();
    }

    @Test
    @DisplayName("보류는 사용자 단위다 — 다른 사용자는 계속 호출할 수 있다")
    void holdIsPerUser() {
        guard.hold(USER_ID, "30");

        assertThat(guard.isOnHold(USER_ID)).isTrue();
        assertThat(guard.isOnHold(2L)).isFalse();
    }

    @Test
    @DisplayName("Retry-After가 없으면 기본 60초로 보류한다")
    void usesDefaultWhenHeaderMissing() {
        assertThat(guard.parseRetryAfter(null)).isEqualTo(Duration.ofSeconds(60));
        assertThat(guard.parseRetryAfter("  ")).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    @DisplayName("해석할 수 없는 Retry-After도 기본값으로 처리한다 (예외를 던지지 않는다)")
    void usesDefaultWhenHeaderUnparseable() {
        assertThat(guard.parseRetryAfter("soon")).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    @DisplayName("Retry-After는 HTTP-date 형식도 해석한다 (RFC 9110)")
    void parsesHttpDateFormat() {
        String httpDate = ZonedDateTime.now(ZoneOffset.UTC)
                .plusSeconds(120)
                .format(DateTimeFormatter.RFC_1123_DATE_TIME);

        Duration parsed = guard.parseRetryAfter(httpDate);

        // 파싱 시점 차이로 정확히 120초가 아닐 수 있다.
        assertThat(parsed).isBetween(Duration.ofSeconds(110), Duration.ofSeconds(120));
    }

    @Test
    @DisplayName("과도하게 큰 Retry-After는 상한(5분)으로 자른다 — 위젯이 몇 시간씩 죽으면 안 된다")
    void clampsExcessiveRetryAfter() {
        assertThat(guard.parseRetryAfter("86400")).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    @DisplayName("음수/과거 시각 Retry-After는 최소값(1초)으로 올린다")
    void clampsNegativeRetryAfter() {
        assertThat(guard.parseRetryAfter("-10")).isEqualTo(Duration.ofSeconds(1));

        String pastDate = ZonedDateTime.ofInstant(Instant.now().minusSeconds(600), ZoneOffset.UTC)
                .format(DateTimeFormatter.RFC_1123_DATE_TIME);
        assertThat(guard.parseRetryAfter(pastDate)).isEqualTo(Duration.ofSeconds(1));
    }

    @Test
    @DisplayName("★ Redis가 죽어도 호출을 막지 않는다 (fail-open) — 보호 장치가 장애점이 되면 안 된다")
    void failsOpenWhenCacheStoreThrows() {
        JiraRateLimitGuard failing = new JiraRateLimitGuard(new ExplodingCacheStore());

        assertThat(failing.isOnHold(USER_ID)).isFalse();
        // 보류 설정이 실패해도 예외가 호출자에게 새어 나가지 않는다.
        failing.hold(USER_ID, "30");
    }

    /** 모든 연산이 실패하는 저장소. Redis 장애 상황을 흉내 낸다. */
    private static class ExplodingCacheStore implements CacheStore {
        @Override
        public String get(String key) {
            throw new IllegalStateException("redis down");
        }

        @Override
        public void set(String key, String value, Duration ttl) {
            throw new IllegalStateException("redis down");
        }

        @Override
        public boolean setIfAbsent(String key, String value, Duration ttl) {
            throw new IllegalStateException("redis down");
        }

        @Override
        public void delete(String key) {
            throw new IllegalStateException("redis down");
        }
    }
}
