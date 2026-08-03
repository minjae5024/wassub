package com.sixmen.backend.integration.notion.template.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.integration.notion.template.domain.NotionTemplateSetting;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest
class NotionTemplateSettingRepositoryTest {

    @Autowired private NotionTemplateSettingRepository settingRepository;
    @Autowired private NotionDatabaseMappingRepository mappingRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void Workspace와_목적은_유일하고_조회된다() {
        NotionTemplateSetting setting = NotionTemplateSetting.create(
                7L, NotionDatabasePurpose.MEETING, 20L, "회의", "# 회의");
        settingRepository.saveAndFlush(setting);

        assertThat(settingRepository.findByWorkspaceIdAndPurpose(7L, NotionDatabasePurpose.MEETING))
                .contains(setting);
        assertThatThrownBy(() -> settingRepository.saveAndFlush(NotionTemplateSetting.create(
                7L, NotionDatabasePurpose.MEETING, 21L, "다른 회의", "# 다른 회의")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void Markdown_원문과_데이터베이스_매핑을_저장한다() {
        String markdown = "\n# 회의\n";
        settingRepository.saveAndFlush(NotionTemplateSetting.create(
                7L, NotionDatabasePurpose.MEETING, 20L, "회의", markdown));
        entityManager.clear();

        NotionTemplateSetting found = settingRepository.findByWorkspaceIdAndPurpose(7L, NotionDatabasePurpose.MEETING)
                .orElseThrow();

        assertThat(found.getDatabaseMappingId()).isEqualTo(20L);
        assertThat(found.getMarkdown()).isEqualTo(markdown);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void Workspace와_목적_잠금_조회는_동시_트랜잭션을_직렬화한다() throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> mappingRepository.saveAndFlush(activeMapping()));
        CountDownLatch firstLocked = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        CountDownLatch secondReturned = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<?> first = executor.submit(() -> transaction.executeWithoutResult(status -> {
                mappingRepository.findByWorkspaceIdAndPurposeForUpdate(991L, NotionDatabasePurpose.MEETING)
                        .orElseThrow();
                firstLocked.countDown();
                await(releaseFirst);
            }));
            assertThat(firstLocked.await(5, TimeUnit.SECONDS)).isTrue();

            Future<?> second = executor.submit(() -> transaction.executeWithoutResult(status -> {
                secondStarted.countDown();
                mappingRepository.findByWorkspaceIdAndPurposeForUpdate(991L, NotionDatabasePurpose.MEETING)
                        .orElseThrow();
                secondReturned.countDown();
            }));
            assertThat(secondStarted.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(secondReturned.await(500, TimeUnit.MILLISECONDS)).isFalse();

            releaseFirst.countDown();
            first.get(5, TimeUnit.SECONDS);
            second.get(5, TimeUnit.SECONDS);
            assertThat(secondReturned.getCount()).isZero();
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
            transaction.executeWithoutResult(status -> mappingRepository.deleteAll());
        }
    }

    private NotionDatabaseMapping activeMapping() {
        Clock clock = Clock.fixed(Instant.parse("2026-07-31T00:00:00Z"), ZoneOffset.UTC);
        NotionDatabaseMapping mapping = NotionDatabaseMapping.create(
                991L, NotionDatabasePurpose.MEETING, "parent", clock);
        mapping.claim(clock);
        mapping.recordDatabaseId("database", clock);
        mapping.activate("data-source", "https://www.notion.so/database", clock);
        return mapping;
    }

    private void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("동시성 테스트 대기가 중단되었습니다.", exception);
        }
    }
}
