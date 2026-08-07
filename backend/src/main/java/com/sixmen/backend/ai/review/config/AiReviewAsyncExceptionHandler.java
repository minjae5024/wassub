package com.sixmen.backend.ai.review.config;

import java.lang.reflect.Method;
import java.util.Arrays;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.stereotype.Component;

/**
 * {@code @Async void} 메서드에서 터진 예외를 받는다.
 *
 * <p>없으면 Spring 기본 핸들러가 스택트레이스만 남겨 <b>어느 MR의 리뷰가 유실됐는지 알 수 없다.</b>
 * {@code AiReviewDispatcher.dispatchMrReview}는 웹훅 스레드가 아니라 executor 스레드에서 돌기
 * 때문에 호출부 {@code try-catch}로는 잡히지 않는다 — 실패를 추적할 유일한 지점이 여기다.
 *
 * <p>⚠️ <b>{@code AsyncConfigurer}로 만들지 않는다.</b> Spring은 {@code AsyncConfigurer}를
 * <b>하나만</b> 허용해서, 구현하면 테스트의 {@code SyncAsyncTestConfig}(공지 분석 테스트가 쓰는
 * 동기 executor)와 충돌해 그쪽 테스트가 깨진다. 여기서는 {@link AsyncUncaughtExceptionHandler}
 * 빈만 제공하고 executor는 Boot 기본값을 그대로 둔다.
 */
@Slf4j
@Component
public class AiReviewAsyncExceptionHandler implements AsyncUncaughtExceptionHandler {

    /** 64자 넘는 인자는 버린다 — 앞으로 다른 @Async 메서드가 늘어도 민감값이 로그로 새지 않게. */
    private static final int MAX_PARAM_LENGTH = 64;

    @Override
    public void handleUncaughtException(Throwable throwable, Method method, Object... params) {
        log.error("비동기 작업이 실패했습니다: method={}, params={}",
                method.getName(), summarize(params), throwable);
    }

    private String summarize(Object... params) {
        return Arrays.stream(params)
                .map(String::valueOf)
                .filter(value -> value.length() <= MAX_PARAM_LENGTH)
                .toList()
                .toString();
    }
}
