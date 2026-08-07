package com.sixmen.backend.integration.jira.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * 2단계 캐시 — 캐시 / single-flight / stale 폴백.
 */
class SingleFlightCacheTest {

    private static final String KEY = "w:14357:sprint";
    private static final Duration TTL = Duration.ofSeconds(45);
    private static final TypeReference<List<String>> TYPE = new TypeReference<>() {
    };

    private FakeCacheStore store;
    private SingleFlightCache cache;

    @BeforeEach
    void setUp() {
        store = new FakeCacheStore();
        cache = new SingleFlightCache(store, new ObjectMapper(), new JiraCacheRevalidator());
    }

    @Test
    @DisplayName("첫 호출은 loader를 부르고, 이후 TTL 안에서는 캐시를 쓴다")
    void cachesAfterFirstLoad() {
        AtomicInteger calls = new AtomicInteger();

        List<String> first = cache.getOrLoad(KEY, TTL, TYPE, () -> {
            calls.incrementAndGet();
            return List.of("a", "b");
        });
        List<String> second = cache.getOrLoad(KEY, TTL, TYPE, () -> {
            calls.incrementAndGet();
            return List.of("changed");
        });

        assertThat(first).containsExactly("a", "b");
        assertThat(second).containsExactly("a", "b");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("TTL이 지나면 다시 loader를 부른다")
    void reloadsAfterTtl() {
        AtomicInteger calls = new AtomicInteger();
        cache.getOrLoad(KEY, TTL, TYPE, () -> List.of("v" + calls.incrementAndGet()));

        store.advance(TTL.plusSeconds(1));
        List<String> reloaded = cache.getOrLoad(KEY, TTL, TYPE, () -> List.of("v" + calls.incrementAndGet()));

        assertThat(reloaded).containsExactly("v2");
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("★ 동시 요청 20건이 몰려도 Jira 호출은 1회다 (single-flight)")
    void collapsesConcurrentLoadsIntoOne() throws Exception {
        int threads = 20;
        AtomicInteger loaderCalls = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    try {
                        start.await();
                        cache.getOrLoad(KEY, TTL, TYPE, () -> {
                            loaderCalls.incrementAndGet();
                            sleep(150);   // Jira 왕복 시간을 흉내 낸다
                            return List.of("shared");
                        });
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }

            start.countDown();
            assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        }

        // 이 단언이 깨지면 SSE 팬아웃 시 브라우저 수만큼 Jira를 호출하게 된다.
        assertThat(loaderCalls.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("loader가 실패하면 캐시에 남기지 않는다")
    void doesNotCacheFailures() {
        assertThatThrownBy(() -> cache.getOrLoad(KEY, TTL, TYPE, () -> {
            throw JiraApiException.forbidden();
        })).isInstanceOf(JiraApiException.class);

        assertThat(store.containsKey(KEY)).isFalse();
        // 다음 호출은 정상적으로 다시 시도할 수 있어야 한다.
        assertThat(cache.getOrLoad(KEY, TTL, TYPE, () -> List.of("recovered"))).containsExactly("recovered");
    }

    @Test
    @DisplayName("실패해도 락은 반드시 풀린다")
    void releasesLockOnFailure() {
        assertThatThrownBy(() -> cache.getOrLoad(KEY, TTL, TYPE, () -> {
            throw JiraApiException.forbidden();
        })).isInstanceOf(JiraApiException.class);

        assertThat(store.containsKey("lock:" + KEY)).isFalse();
    }

    @Test
    @DisplayName("Jira가 503이면 마지막 정상값(stale)을 돌려준다")
    void fallsBackToStaleOnUnavailable() {
        cache.loadWithStaleFallback(KEY, TTL, TYPE, () -> List.of("last-good"));
        store.advance(TTL.plusSeconds(1));   // 본 캐시는 만료, stale은 6시간이라 살아 있다

        List<String> result = cache.loadWithStaleFallback(KEY, TTL, TYPE, () -> {
            throw JiraApiException.unavailable(new RuntimeException("timeout"));
        });

        assertThat(result).containsExactly("last-good");
    }

    @Test
    @DisplayName("stale 백업이 없으면 503을 그대로 올린다")
    void propagatesWhenNoStaleAvailable() {
        assertThatThrownBy(() -> cache.loadWithStaleFallback(KEY, TTL, TYPE, () -> {
            throw JiraApiException.unavailable(new RuntimeException("timeout"));
        }))
                .isInstanceOf(JiraApiException.class)
                .satisfies(e -> assertThat(((JiraApiException) e).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test
    @DisplayName("403 같은 권한 오류는 stale로 감추지 않는다")
    void doesNotMaskPermissionErrorsWithStale() {
        cache.loadWithStaleFallback(KEY, TTL, TYPE, () -> List.of("last-good"));
        store.advance(TTL.plusSeconds(1));

        // 권한이 없어진 사용자에게 예전 데이터를 보여주면 안 된다.
        assertThatThrownBy(() -> cache.loadWithStaleFallback(KEY, TTL, TYPE, () -> {
            throw JiraApiException.forbidden();
        }))
                .isInstanceOf(JiraApiException.class)
                .satisfies(e -> assertThat(((JiraApiException) e).getStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("evict하면 다음 조회에서 다시 가져온다 (3단계 웹훅 무효화 경로)")
    void evictForcesReload() {
        cache.getOrLoad(KEY, TTL, TYPE, () -> List.of("old"));
        cache.evict(KEY);

        assertThat(cache.getOrLoad(KEY, TTL, TYPE, () -> List.of("new"))).containsExactly("new");
    }

    @Test
    @DisplayName("깨진 캐시 값은 폐기하고 새로 채운다 (DTO 모양이 바뀐 배포 직후)")
    void discardsUnreadableCacheValue() {
        store.set(KEY, "{ this is not valid json", TTL);

        assertThat(cache.getOrLoad(KEY, TTL, TYPE, () -> List.of("fresh"))).containsExactly("fresh");
    }

    private static final Runnable NOOP = () -> {
    };

    @Test
    @DisplayName("SWR: 캐시가 fresh면 즉시 반환하고 재적재하지 않는다")
    void swrReturnsFreshWithoutRevalidate() {
        AtomicInteger calls = new AtomicInteger();
        cache.loadStaleWhileRevalidate(KEY, TTL, TYPE, () -> {
            calls.incrementAndGet();
            return List.of("v1");
        }, NOOP);

        List<String> again = cache.loadStaleWhileRevalidate(KEY, TTL, TYPE, () -> {
            calls.incrementAndGet();
            return List.of("v2");
        }, NOOP);

        assertThat(again).containsExactly("v1");
        assertThat(calls.get()).isEqualTo(1); // fresh라 loader를 다시 부르지 않는다
    }

    @Test
    @DisplayName("SWR: 만료됐지만 stale이 있으면 옛 값을 즉시 주고 뒤에서 재적재한다")
    void swrServesStaleThenRevalidates() {
        cache.loadStaleWhileRevalidate(KEY, TTL, TYPE, () -> List.of("old"), NOOP);
        store.advance(TTL.plusSeconds(1)); // 본 캐시 만료, stale(6h)은 살아 있다

        AtomicInteger revalidateCalls = new AtomicInteger();
        List<String> served = cache.loadStaleWhileRevalidate(KEY, TTL, TYPE, () -> {
            revalidateCalls.incrementAndGet();
            return List.of("new");
        }, NOOP);

        assertThat(served).containsExactly("old");        // 즉시 옛 값
        assertThat(revalidateCalls.get()).isEqualTo(1);    // 백그라운드 재적재 1회(테스트에선 인라인)
        // 재적재 뒤 캐시는 최신으로 갱신돼 있다
        assertThat(cache.loadStaleWhileRevalidate(KEY, TTL, TYPE, () -> List.of("unused"), NOOP))
                .containsExactly("new");
    }

    @Test
    @DisplayName("SWR: 재적재 값이 바뀌었을 때만 onChanged가 실행된다 (무한루프 방지)")
    void swrFiresOnChangedOnlyWhenValueChanges() {
        cache.loadStaleWhileRevalidate(KEY, TTL, TYPE, () -> List.of("old"), NOOP);
        AtomicInteger changed = new AtomicInteger();

        store.advance(TTL.plusSeconds(1));
        cache.loadStaleWhileRevalidate(KEY, TTL, TYPE, () -> List.of("new"), changed::incrementAndGet);
        assertThat(changed.get()).isEqualTo(1); // old → new: 변경됨

        store.advance(TTL.plusSeconds(1));
        cache.loadStaleWhileRevalidate(KEY, TTL, TYPE, () -> List.of("new"), changed::incrementAndGet);
        assertThat(changed.get()).isEqualTo(1); // new → new: 그대로라 알림 없음
    }

    @Test
    @DisplayName("SWR: 콜드(stale도 없음)면 블로킹 로드로 폴백한다")
    void swrBlocksWhenCold() {
        AtomicInteger calls = new AtomicInteger();
        List<String> result = cache.loadStaleWhileRevalidate(KEY, TTL, TYPE, () -> {
            calls.incrementAndGet();
            return List.of("cold");
        }, NOOP);

        assertThat(result).containsExactly("cold");
        assertThat(calls.get()).isEqualTo(1);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
