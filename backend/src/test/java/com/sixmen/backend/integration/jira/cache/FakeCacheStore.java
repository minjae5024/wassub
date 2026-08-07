package com.sixmen.backend.integration.jira.cache;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 테스트용 인메모리 {@link CacheStore}.
 *
 * <p>{@code setIfAbsent}의 원자성을 {@link ConcurrentHashMap#putIfAbsent}로 흉내 내 동시성
 * 테스트가 실제 Redis 없이도 의미를 갖게 한다. TTL은 만료 시각을 함께 저장해 판정한다.
 */
public class FakeCacheStore implements CacheStore {

    private record Entry(String value, Instant expiresAt) {
        boolean isExpired(Instant now) {
            return now.isAfter(expiresAt);
        }
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    /** 테스트에서 시간을 앞당길 때 쓰는 오프셋. */
    private volatile Duration clockShift = Duration.ZERO;

    private Instant now() {
        return Instant.now().plus(clockShift);
    }

    public void advance(Duration duration) {
        clockShift = clockShift.plus(duration);
    }

    @Override
    public String get(String key) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return null;
        }
        if (entry.isExpired(now())) {
            entries.remove(key);
            return null;
        }
        return entry.value();
    }

    @Override
    public void set(String key, String value, Duration ttl) {
        entries.put(key, new Entry(value, now().plus(ttl)));
    }

    @Override
    public boolean setIfAbsent(String key, String value, Duration ttl) {
        // 만료된 값이 남아 있으면 먼저 걷어낸다 (Redis의 TTL 만료와 같은 효과).
        get(key);
        return entries.putIfAbsent(key, new Entry(value, now().plus(ttl))) == null;
    }

    @Override
    public void delete(String key) {
        entries.remove(key);
    }

    public boolean containsKey(String key) {
        return get(key) != null;
    }
}
