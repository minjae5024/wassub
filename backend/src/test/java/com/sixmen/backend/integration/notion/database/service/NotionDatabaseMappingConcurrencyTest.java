package com.sixmen.backend.integration.notion.database.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** prepare와 외부 API 결과 기록이 겹칠 때 실제 DB 잠금이 최신 매핑 상태를 보존하는지 검증한다. */
@DataJpaTest
class NotionDatabaseMappingConcurrencyTest {

    private static final Clock PAST_CLOCK = Clock.fixed(
            Instant.parse("2026-07-31T00:00:00Z"), ZoneOffset.UTC);
    private static final Clock CURRENT_CLOCK = Clock.fixed(
            Instant.parse("2026-07-31T00:20:00Z"), ZoneOffset.UTC);

    @Autowired private WorkspaceRepository workspaceRepository;
    @Autowired private NotionDatabaseMappingRepository mappingRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    /** databaseId 기록 중 prepare가 이전 CREATING snapshot을 저장해 식별자를 잃어서는 안 된다. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void prepare_waitsForRecordDatabaseIdAndReadsCommittedIdentifier() throws Exception {
        Seed seed = seed("record-race", false);

        List<NotionDatabaseWorkItem> prepared = raceWithPrepare(seed, service ->
                service.recordDatabaseId(seed.mappingId(), "database-recorded"));

        assertThat(prepared.getFirst().status()).isEqualTo(NotionDatabaseMappingStatus.FAILED);
        assertThat(prepared.getFirst().databaseId()).isEqualTo("database-recorded");
        assertThat(mappingRepository.findById(seed.mappingId()).orElseThrow().getDatabaseId())
                .isEqualTo("database-recorded");
        cleanup(seed.workspaceId());
    }

    /** 활성화 중 prepare가 이전 CREATING snapshot을 기준으로 조정 필요 상태를 반환해서는 안 된다. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void prepare_waitsForActivateAndReturnsActiveMapping() throws Exception {
        Seed seed = seed("activate-race", true);

        List<NotionDatabaseWorkItem> prepared = raceWithPrepare(seed, service ->
                service.activate(seed.mappingId(), "data-source-active", "https://notion.so/database-active"));

        assertThat(prepared.getFirst().status()).isEqualTo(NotionDatabaseMappingStatus.ACTIVE);
        assertThat(prepared.getFirst().dataSourceId()).isEqualTo("data-source-active");
        assertThat(mappingRepository.findById(seed.mappingId()).orElseThrow().getStatus())
                .isEqualTo(NotionDatabaseMappingStatus.ACTIVE);
        cleanup(seed.workspaceId());
    }

    private List<NotionDatabaseWorkItem> raceWithPrepare(
            Seed seed,
            java.util.function.Consumer<NotionDatabaseMappingStateService> transition
    ) throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        NotionDatabaseMappingStateService transitionService = new NotionDatabaseMappingStateService(
                workspaceRepository, mappingRepository, PAST_CLOCK);
        NotionDatabaseMappingStateService prepareService = new NotionDatabaseMappingStateService(
                workspaceRepository, mappingRepository, CURRENT_CLOCK);
        CountDownLatch transitionFlushed = new CountDownLatch(1);
        CountDownLatch releaseTransition = new CountDownLatch(1);
        CountDownLatch prepareStarted = new CountDownLatch(1);
        CountDownLatch prepareReturned = new CountDownLatch(1);
        AtomicReference<List<NotionDatabaseWorkItem>> result = new AtomicReference<>();
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<?> first = executor.submit(() -> transaction.executeWithoutResult(status -> {
                transition.accept(transitionService);
                transitionFlushed.countDown();
                await(releaseTransition);
            }));
            assertThat(transitionFlushed.await(5, TimeUnit.SECONDS)).isTrue();

            Future<?> second = executor.submit(() -> transaction.executeWithoutResult(status -> {
                prepareStarted.countDown();
                result.set(prepareService.prepare(seed.workspaceId(), "parent-page"));
                prepareReturned.countDown();
            }));
            assertThat(prepareStarted.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(prepareReturned.await(500, TimeUnit.MILLISECONDS)).isFalse();

            releaseTransition.countDown();
            first.get(5, TimeUnit.SECONDS);
            second.get(5, TimeUnit.SECONDS);
            assertThat(prepareReturned.getCount()).isZero();
            return result.get();
        } finally {
            releaseTransition.countDown();
            executor.shutdownNow();
        }
    }

    private Seed seed(String workspaceName, boolean withDatabaseId) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(status -> {
            Workspace workspace = workspaceRepository.saveAndFlush(Workspace.create(workspaceName));
            NotionDatabaseMapping mapping = NotionDatabaseMapping.create(
                    workspace.getId(), NotionDatabasePurpose.MEETING, "parent-page", PAST_CLOCK);
            mapping.claim(PAST_CLOCK);
            if (withDatabaseId) {
                mapping.recordDatabaseId("database-active", PAST_CLOCK);
            }
            mappingRepository.saveAndFlush(mapping);
            return new Seed(workspace.getId(), mapping.getId());
        });
    }

    private void cleanup(Long workspaceId) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> {
            mappingRepository.deleteAll();
            workspaceRepository.deleteById(workspaceId);
        });
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("동시성 테스트 대기가 중단되었습니다.", exception);
        }
    }

    private record Seed(Long workspaceId, Long mappingId) {
    }
}
