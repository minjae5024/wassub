package com.sixmen.backend.integration.notion.document.service;

import static com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose.MEETING;
import static com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreationStatus.COMPLETED;
import static com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreationStatus.FAILED;
import static com.sixmen.backend.integration.notion.document.domain.NotionDocumentFailureCode.BAD_REQUEST;
import static com.sixmen.backend.integration.notion.document.service.NotionDocumentClaimDisposition.IN_PROGRESS;
import static com.sixmen.backend.integration.notion.document.service.NotionDocumentClaimDisposition.NEW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreation;
import com.sixmen.backend.integration.notion.document.repository.NotionDocumentCreationRepository;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAttribute;
import org.springframework.transaction.interceptor.TransactionAttributeSource;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Verifies document idempotency and terminal transitions through Spring's real transaction proxy
 * and an H2-backed JPA repository. Each worker receives its own transaction from the production
 * writer bean, so uniqueness rollback and pessimistic-lock behavior cannot be hidden by Mockito.
 */
@DataJpaTest
@Import({
        NotionDocumentCreationStateService.class,
        NotionDocumentCreationStateWriter.class,
        NotionDocumentCreationStateTransactionTest.ClockConfiguration.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class NotionDocumentCreationStateTransactionTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-08-02T00:00:00Z"), ZoneOffset.UTC);
    private static final long TIMEOUT_SECONDS = 5L;

    @Autowired private NotionDocumentCreationRepository repository;
    @Autowired private NotionDocumentCreationStateService stateService;
    @Autowired private NotionDocumentCreationStateWriter stateWriter;
    @Autowired private TransactionAttributeSource transactionAttributeSource;
    @Autowired private PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanBefore() {
        repository.deleteAllInBatch();
    }

    @AfterEach
    void cleanAfter() {
        repository.deleteAllInBatch();
    }

    /**
     * Proves a uniqueness violation ends inside {@code createNew}'s independent transaction, so a
     * later locked read is not poisoned by rollback-only state and observes the original owner.
     */
    @Test
    void duplicateCreateRollsBackBeforeLaterExistingClaim() throws Exception {
        NotionDocumentClaimRequest request = request("duplicate-key");
        AtomicReference<NotionDocumentCreationClaim> later = new AtomicReference<>();
        TransactionTemplate outer = new TransactionTemplate(transactionManager);

        // ponytail: the outer transaction makes this a runtime proof of REQUIRES_NEW; a REQUIRED
        // uniqueness failure would poison the caller transaction and prevent the clean locked read.
        outer.executeWithoutResult(status -> {
            assertThat(stateWriter.createNew(request).disposition()).isEqualTo(NEW);
            assertThatThrownBy(() -> stateWriter.createNew(request))
                    .isInstanceOf(DataIntegrityViolationException.class);
            later.set(stateWriter.claimExisting(request));
        });

        assertThat(later.get().disposition()).isEqualTo(IN_PROGRESS);
        assertThat(repository.count()).isEqualTo(1L);
        assertRequiresNewProxy();
    }

    /**
     * Starts two first claims at the same barrier and verifies uniqueness plus rollback recovery
     * choose one remote-call owner while the other caller receives a safe non-owner disposition.
     */
    @Test
    void concurrentFirstClaimsProduceOneNewOwnerWithoutDuplicateRows() throws Exception {
        List<NotionDocumentCreationClaim> claims = race(
                () -> claim("first-claim-key"),
                () -> claim("first-claim-key"));

        assertThat(claims).extracting(NotionDocumentCreationClaim::disposition)
                .containsExactlyInAnyOrder(NEW, IN_PROGRESS);
        assertThat(repository.count()).isEqualTo(1L);
        assertThat(repository.findByWorkspaceIdAndIdempotencyKey(10L, "first-claim-key"))
                .isPresent();
    }

    /**
     * Races two mutually exclusive terminal callbacks against the same processing row. The row lock
     * must let one transition commit and make the delayed callback fail its domain precondition.
     */
    @Test
    void concurrentTerminalTransitionsAllowOnlyOneWinner() throws Exception {
        Long creationId = stateWriter.createNew(request("terminal-key")).creation().getId();

        List<TerminalAttempt> attempts = race(
                () -> terminalAttempt(() -> stateService.complete(
                        creationId, "page-1", "https://notion.so/page-1")),
                () -> terminalAttempt(() -> stateService.fail(creationId, BAD_REQUEST)));

        assertThat(attempts).containsExactlyInAnyOrder(TerminalAttempt.WON, TerminalAttempt.REJECTED);
        NotionDocumentCreation stored = repository.findById(creationId).orElseThrow();
        assertThat(stored.getStatus()).isIn(COMPLETED, FAILED);
        if (stored.getStatus() == COMPLETED) {
            assertThat(stored.getNotionPageId()).isEqualTo("page-1");
            assertThat(stored.getFailureCode()).isNull();
        } else {
            assertThat(stored.getNotionPageId()).isNull();
            assertThat(stored.getFailureCode()).isEqualTo(BAD_REQUEST);
        }
    }

    private NotionDocumentCreationClaim claim(String key) {
        return stateService.claim(
                10L, 20L, MEETING, 30L, 40L, key, "Meeting - 2026-08-02");
    }

    private NotionDocumentClaimRequest request(String key) {
        return new NotionDocumentClaimRequest(
                10L, 20L, MEETING, 30L, 40L, key, "Meeting - 2026-08-02");
    }

    private void assertRequiresNewProxy() throws NoSuchMethodException {
        assertThat(AopUtils.isAopProxy(stateWriter)).isTrue();
        Method method = NotionDocumentCreationStateWriter.class.getMethod(
                "createNew", NotionDocumentClaimRequest.class);
        TransactionAttribute attribute = transactionAttributeSource.getTransactionAttribute(
                method, NotionDocumentCreationStateWriter.class);
        assertThat(attribute).isNotNull();
        assertThat(attribute.getPropagationBehavior())
                .isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    private static TerminalAttempt terminalAttempt(Runnable transition) {
        try {
            transition.run();
            return TerminalAttempt.WON;
        } catch (IllegalStateException expectedLateTransition) {
            return TerminalAttempt.REJECTED;
        }
    }

    private static <T> List<T> race(Callable<T> first, Callable<T> second) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        // ponytail: the barrier aligns transaction entry without timing sleeps, while every wait is
        // bounded so a broken lock or missing participant fails the test instead of hanging the suite.
        Future<T> firstFuture = executor.submit(() -> {
            start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return first.call();
        });
        Future<T> secondFuture = executor.submit(() -> {
            start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return second.call();
        });
        try {
            return List.of(
                    firstFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    secondFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } finally {
            firstFuture.cancel(true);
            secondFuture.cancel(true);
            executor.shutdownNow();
            executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
    }

    private enum TerminalAttempt {
        WON,
        REJECTED
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        Clock notionDocumentTransactionTestClock() {
            return CLOCK;
        }
    }
}
