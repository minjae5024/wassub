package com.sixmen.backend.ai.notice.service;

import java.util.concurrent.Executor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.scheduling.annotation.AsyncConfigurer;

/**
 * {@code @Async} 메서드를 호출 스레드에서 즉시 동기 실행하도록 바꾼다.
 *
 * <p>대부분의 비즈니스 로직 테스트(정상 흐름, {@code DISPATCH_FAILED} 전이)는 이 설정으로
 * 결정론적으로 검증한다. {@code @TransactionalEventListener(AFTER_COMMIT)} 자체가 커밋 이후에만
 * 실행되는지는 이 설정을 쓰지 않는 별도 테스트(Awaitility)로 검증한다
 * (mattermost-webhook-confirmed-decisions.md §3-15).
 */
@TestConfiguration
public class SyncAsyncTestConfig implements AsyncConfigurer {

    @Override
    public Executor getAsyncExecutor() {
        return new SyncTaskExecutor();
    }
}
