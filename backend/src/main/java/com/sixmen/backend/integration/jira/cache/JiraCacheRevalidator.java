package com.sixmen.backend.integration.jira.cache;

import java.time.Duration;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * SWR(stale-while-revalidate) 백그라운드 재적재를 비동기로 실행한다.
 *
 * <p>{@link SingleFlightCache}가 자기 {@code @Async} 메서드를 직접 부르면 스프링 프록시
 * self-invocation이라 비동기가 걸리지 않는다. 그래서 별도 빈으로 분리하고, 재적재 대상 캐시는
 * 인자로 받는다(캐시→revalidator 단방향 의존 — 순환 의존 회피).
 *
 * <p>{@code @EnableAsync}는 {@code AsyncSchedulingConfig}에서 이미 활성화돼 있다.
 */
@Slf4j
@Component
public class JiraCacheRevalidator {

    /**
     * 만료됐지만 stale 백업이 있는 키를 백그라운드에서 다시 적재한다. 실패는 로그만 남기고 삼킨다
     * (stale이 그대로 유지되므로 사용자에게 영향이 없다).
     *
     * @param onChanged 재적재 값이 <b>직전 정상값과 다를 때만</b> 실행된다. 값이 그대로면 실행하지
     *                  않는다 — 재조회→재적재가 무한히 반복되는 루프를 막기 위해서다(2단계 SSE publish 연결점).
     */
    @Async
    public void revalidate(
            SingleFlightCache cache,
            String key,
            Duration ttl,
            Supplier<?> loader,
            Runnable onChanged
    ) {
        boolean changed = cache.refreshUnderLock(key, ttl, loader);
        if (changed && onChanged != null) {
            try {
                onChanged.run();
            } catch (RuntimeException e) {
                log.warn("재적재 후 변경 알림에 실패했습니다: key={}", key, e);
            }
        }
    }
}
