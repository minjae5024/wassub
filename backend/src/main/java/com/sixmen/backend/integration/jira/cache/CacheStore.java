package com.sixmen.backend.integration.jira.cache;

import java.time.Duration;

/**
 * 캐시 저장소의 최소 연산.
 *
 * <p>{@link SingleFlightCache}의 갱신 경합 로직을 Redis 없이도 검증할 수 있도록 분리했다.
 * 운영 구현은 {@link RedisCacheStore} 하나뿐이다.
 */
public interface CacheStore {

    /**
     * @return 없으면 {@code null}
     */
    String get(String key);

    void set(String key, String value, Duration ttl);

    /**
     * 키가 없을 때만 저장한다 (Redis {@code SET NX}).
     *
     * @return 저장에 성공하면 true. 이미 값이 있으면 false
     */
    boolean setIfAbsent(String key, String value, Duration ttl);

    void delete(String key);
}
