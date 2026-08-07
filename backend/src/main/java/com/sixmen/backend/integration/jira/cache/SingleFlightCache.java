package com.sixmen.backend.integration.jira.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import java.time.Duration;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * 캐시 + single-flight + stale 폴백.
 *
 * <p>세 가지를 한다.
 * <ol>
 *   <li><b>캐시</b>: 팀원 N명이 같은 보드를 봐도 Jira 호출은 TTL당 1회로 줄어든다</li>
 *   <li><b>single-flight</b>: 캐시가 만료된 순간 동시 요청 N건이 들어와도 <b>1건만</b> Jira를
 *       호출하고 나머지는 그 결과를 기다린다. 웹훅·SSE 도입 후 팬아웃으로 동시 재요청이 몰릴 때
 *       필요하다(위젯-구현-계획 §6)</li>
 *   <li><b>stale 폴백</b>: Jira가 5xx·타임아웃일 때 마지막 정상값을 돌려준다. 외부 장애가 대시보드
 *       전체 장애로 번지지 않게 한다(§4.7)</li>
 * </ol>
 *
 * <p><b>오류는 캐시하지 않는다.</b> 실패를 TTL 동안 붙잡고 있으면 복구가 그만큼 늦어진다.
 */
@Slf4j
@Component
public class SingleFlightCache {

    private static final String LOCK_PREFIX = "lock:";
    private static final String STALE_SUFFIX = ":stale";

    /** 락 보유 시간. Jira 호출이 이보다 오래 걸리면 다른 요청이 직접 호출하게 된다. */
    private static final Duration LOCK_TTL = Duration.ofSeconds(10);
    /** 서킷이 열렸을 때 돌려줄 백업값의 수명. */
    private static final Duration STALE_TTL = Duration.ofHours(6);

    /** 락을 못 잡은 요청이 결과를 기다리는 최대 시간. */
    private static final Duration WAIT_TIMEOUT = Duration.ofSeconds(3);
    private static final long POLL_INTERVAL_MS = 50;

    private final CacheStore store;
    private final ObjectMapper objectMapper;
    private final JiraCacheRevalidator revalidator;

    public SingleFlightCache(
            CacheStore store,
            @Qualifier("cacheObjectMapper") ObjectMapper objectMapper,
            JiraCacheRevalidator revalidator
    ) {
        this.store = store;
        this.objectMapper = objectMapper;
        this.revalidator = revalidator;
    }

    /**
     * 캐시에 있으면 그 값을, 없으면 {@code loader}로 채워서 돌려준다.
     *
     * @param key    캐시 키 (예: {@code w:14357:sprint})
     * @param ttl    캐시 수명
     * @param type   역직렬화 타입
     * @param loader 캐시 미스일 때 실제 데이터를 가져오는 함수
     */
    public <T> T getOrLoad(String key, Duration ttl, TypeReference<T> type, Supplier<T> loader) {
        T cached = read(key, type);
        if (cached != null) {
            return cached;
        }

        String lockKey = LOCK_PREFIX + key;
        if (store.setIfAbsent(lockKey, "1", LOCK_TTL)) {
            try {
                // 락을 기다리는 동안 다른 요청이 이미 채웠을 수 있다.
                T filled = read(key, type);
                if (filled != null) {
                    return filled;
                }
                return load(key, ttl, loader);
            } finally {
                store.delete(lockKey);
            }
        }

        return awaitOrLoad(key, ttl, type, loader);
    }

    /**
     * SWR(stale-while-revalidate) 조회 — 화면이 옛 값을 즉시 보고 최신으로 덮어쓰게 한다.
     *
     * <ol>
     *   <li>본 캐시가 <b>fresh</b>(TTL 내)면 즉시 반환한다.</li>
     *   <li>만료됐지만 <b>stale 백업(6h)</b>이 있으면, 그 옛 값을 <b>즉시 반환</b>하고
     *       {@link JiraCacheRevalidator}로 <b>백그라운드 재적재</b>를 건다(요청당 1건, 아래 락으로 코얼레싱).
     *       재적재 값이 직전 값과 다르면 {@code onChanged}가 실행된다.</li>
     *   <li>백업도 없는 <b>콜드</b>면 {@link #getOrLoad}로 폴백해 블로킹 로드한다(첫 로드는 불가피).</li>
     * </ol>
     *
     * <p>{@code getOrLoad}와 달리 만료 시 요청을 블로킹하지 않으므로 첫 페인트가 빨라진다. Jira 호출량은
     * TTL이 방어한다 — 만료됐을 때만 재적재하고, "매 요청 무조건 재적재"는 하지 않는다.
     */
    public <T> T loadStaleWhileRevalidate(
            String key, Duration ttl, TypeReference<T> type, Supplier<T> loader, Runnable onChanged) {
        T fresh = read(key, type);
        if (fresh != null) {
            return fresh;
        }
        T stale = read(key + STALE_SUFFIX, type);
        if (stale != null) {
            revalidator.revalidate(this, key, ttl, loader, onChanged);
            return stale;
        }
        // 콜드: 반환할 백업이 없어 블로킹 로드가 불가피하다.
        return getOrLoad(key, ttl, type, loader);
    }

    /**
     * SWR 백그라운드 재적재. {@link JiraCacheRevalidator}만 호출한다(비동기 경계 밖에서 직접 부르지 말 것).
     *
     * <p>락({@code setIfAbsent})으로 <b>single-flight</b>를 보장한다 — 만료+stale 요청이 몰려도 실제
     * 재적재는 1건만 나간다. 갱신값이 직전 정상값(stale)과 <b>다르면 {@code true}</b>를 반환한다.
     */
    boolean refreshUnderLock(String key, Duration ttl, Supplier<?> loader) {
        String lockKey = LOCK_PREFIX + key;
        if (!store.setIfAbsent(lockKey, "1", LOCK_TTL)) {
            return false; // 이미 다른 재적재가 진행 중이면 이번은 건너뛴다.
        }
        try {
            String previous = store.get(key + STALE_SUFFIX);
            String refreshed = objectMapper.writeValueAsString(loader.get());
            store.set(key, refreshed, ttl);
            store.set(key + STALE_SUFFIX, refreshed, STALE_TTL);
            return !refreshed.equals(previous);
        } catch (Exception e) {
            log.warn("백그라운드 재적재에 실패했습니다. 기존 값을 유지합니다: key={}", key, e);
            return false;
        } finally {
            store.delete(lockKey);
        }
    }

    /**
     * 캐시를 비운다. 웹훅 수신 시 호출한다. stale 백업은 남겨 둔다.
     */
    public void evict(String key) {
        store.delete(key);
    }

    /**
     * 본 캐시와 <b>stale 백업까지</b> 함께 비운다.
     *
     * <p>{@link #evict}(본 키만 삭제)는 다음 SWR 조회가 stale을 즉시 주고 뒤에서 재적재하게 한다
     * (옛값→새값 2회 전달). 반면 웹훅처럼 <b>이미 바뀐 걸 아는</b> 신호에서는 stale까지 지워, 다음
     * 조회가 stale 분기를 건너뛰고 곧바로 fresh를 가져오게 한다(1회 전달). 동시 조회는 여전히
     * single-flight로 Jira 호출 1회에 합쳐진다.
     */
    public void evictIncludingStale(String key) {
        store.delete(key);
        store.delete(key + STALE_SUFFIX);
    }

    private <T> T load(String key, Duration ttl, Supplier<T> loader) {
        try {
            T value = loader.get();
            String json = objectMapper.writeValueAsString(value);
            store.set(key, json, ttl);
            store.set(key + STALE_SUFFIX, json, STALE_TTL);
            return value;
        } catch (JiraApiException e) {
            throw e;
        } catch (Exception e) {
            // 직렬화 실패가 조회 자체를 막지 않도록 값은 그대로 돌려준다.
            log.warn("캐시 저장에 실패했습니다: key={}", key, e);
            return loader.get();
        }
    }

    /**
     * 락을 잡지 못한 요청의 경로. 앞선 요청이 캐시를 채우기를 기다린다.
     *
     * <p>기다려도 안 채워지면(선행 요청 실패·지연) 직접 호출한다. 여기서 무한정 기다리면 선행
     * 요청이 죽었을 때 전부 같이 멈춘다.
     */
    private <T> T awaitOrLoad(String key, Duration ttl, TypeReference<T> type, Supplier<T> loader) {
        long deadline = System.nanoTime() + WAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                Thread.sleep(POLL_INTERVAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            T cached = read(key, type);
            if (cached != null) {
                return cached;
            }
        }

        log.debug("single-flight 대기가 끝났으나 캐시가 비어 있어 직접 조회합니다: key={}", key);
        return load(key, ttl, loader);
    }

    /**
     * Jira 장애 시 마지막 정상값. 없으면 원래 예외를 그대로 올린다.
     */
    public <T> T loadWithStaleFallback(String key, Duration ttl, TypeReference<T> type, Supplier<T> loader) {
        try {
            return getOrLoad(key, ttl, type, loader);
        } catch (JiraApiException e) {
            if (e.getStatus() != HttpStatus.SERVICE_UNAVAILABLE) {
                throw e;
            }
            T stale = read(key + STALE_SUFFIX, type);
            if (stale == null) {
                throw e;
            }
            log.warn("Jira 응답 실패로 마지막 정상값을 반환합니다: key={}", key);
            return stale;
        }
    }

    private <T> T read(String key, TypeReference<T> type) {
        String json = store.get(key);
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            // 배포로 DTO 모양이 바뀌면 예전 값이 남아 있을 수 있다. 버리고 새로 채운다.
            log.warn("캐시 값을 읽지 못해 폐기합니다: key={}", key, e);
            store.delete(key);
            return null;
        }
    }
}
