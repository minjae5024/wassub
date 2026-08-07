package com.sixmen.backend.integration.notion.repository;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.notion.domain.NotionConnection;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 실제 JPA 트랜잭션에서 사용자별 비관적 잠금이 동시 token 갱신을 직렬화하는지 검증한다. */
@SpringBootTest
@ActiveProfiles("test")
class NotionConnectionRepositoryTest {

    @Autowired private NotionConnectionRepository repository;
    @Autowired private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        repository.saveAndFlush(connection());
    }

    @AfterEach
    void tearDown() {
        repository.deleteAll();
    }

    /** 같은 사용자를 두 트랜잭션이 갱신하면 첫 트랜잭션 종료 전까지 두 번째 조회가 완료되면 안 된다. */
    @Test
    void serializesConcurrentRefreshForSameServiceUser() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch firstLocked = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondAttempted = new CountDownLatch(1);
        CountDownLatch secondCompleted = new CountDownLatch(1);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        try {
            Future<?> first = executor.submit(() -> transaction.executeWithoutResult(status -> {
                repository.findByServiceWorkspaceIdForUpdate(7L).orElseThrow();
                firstLocked.countDown();
                await(releaseFirst);
            }));
            assertThat(firstLocked.await(3, SECONDS)).isTrue();

            Future<?> second = executor.submit(() -> transaction.executeWithoutResult(status -> {
                secondAttempted.countDown();
                repository.findByServiceWorkspaceIdForUpdate(7L).orElseThrow();
                secondCompleted.countDown();
            }));
            assertThat(secondAttempted.await(3, SECONDS)).isTrue();
            assertThat(secondCompleted.await(250, MILLISECONDS)).isFalse();

            releaseFirst.countDown();
            first.get(3, SECONDS);
            second.get(3, SECONDS);
            assertThat(secondCompleted.getCount()).isZero();
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
        }
    }

    /** 테스트 스레드의 인터럽트를 보존해 잠금 검증 실패가 조용히 무시되지 않게 한다. */
    private void await(CountDownLatch latch) {
        try {
            if (!latch.await(3, SECONDS)) {
                throw new IllegalStateException("잠금 해제 신호를 기다리는 시간이 초과되었습니다.");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("잠금 검증 스레드가 중단되었습니다.", exception);
        }
    }

    private NotionConnection connection() {
        return NotionConnection.create(7L, "workspace", null, null, "bot", "owner", "bearer",
                "access-cipher", "refresh-cipher", null, Instant.parse("2026-07-22T12:00:00Z"));
    }
}
