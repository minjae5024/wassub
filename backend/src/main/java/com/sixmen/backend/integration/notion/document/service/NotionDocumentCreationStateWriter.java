package com.sixmen.backend.integration.notion.document.service;

import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreation;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentFailureCode;
import com.sixmen.backend.integration.notion.document.repository.NotionDocumentCreationRepository;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Performs one durable state decision per independent transaction.
 *
 * <p>The class deliberately contains no provider client. Its transactions only lock, decide and
 * persist local state, so a slow or ambiguous remote response never holds a database lock open.
 */
@Service
@RequiredArgsConstructor
public class NotionDocumentCreationStateWriter {
    private static final Duration PROCESSING_LEASE = Duration.ofMinutes(10);

    private final NotionDocumentCreationRepository repository;
    private final Clock clock;

    /**
     * Inserts the durable owner of a new idempotency key and flushes uniqueness before returning.
     *
     * @param request validated immutable request snapshot
     * @return a newly processing claim
     */
    // ponytail: REQUIRES_NEW makes a uniqueness failure roll back and finish here, allowing the
    // coordinator to re-read the winning row in a clean transaction instead of a rollback-only one.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public NotionDocumentCreationClaim createNew(NotionDocumentClaimRequest request) {
        NotionDocumentCreation created = repository.saveAndFlush(
                NotionDocumentCreation.start(
                        request.workspaceId(), request.userId(), request.purpose(),
                        request.databaseMappingId(), request.templateSettingId(),
                        request.idempotencyKey(), request.title(), clock));
        return new NotionDocumentCreationClaim(created, NotionDocumentClaimDisposition.NEW);
    }

    /**
     * Locks and classifies an existing idempotency row, persisting any lease or retry transition.
     *
     * @param request validated request whose key identifies the row
     * @return the locked row and its caller disposition
     */
    // ponytail: pessimistic locking serializes decisions for the same key so lease expiry, retry and
    // terminal-state observations cannot race from the same stale PROCESSING/FAILED snapshot.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public NotionDocumentCreationClaim claimExisting(NotionDocumentClaimRequest request) {
        NotionDocumentCreation creation = repository
                .findByWorkspaceIdAndIdempotencyKeyForUpdate(
                        request.workspaceId(), request.idempotencyKey())
                .orElseThrow();
        if (creation.getPurpose() != request.purpose()) {
            return new NotionDocumentCreationClaim(
                    creation, NotionDocumentClaimDisposition.REQUEST_CONFLICT);
        }
        return switch (creation.getStatus()) {
            case COMPLETED -> new NotionDocumentCreationClaim(
                    creation, NotionDocumentClaimDisposition.REPLAYED);
            case RECONCILIATION_REQUIRED -> new NotionDocumentCreationClaim(
                    creation, NotionDocumentClaimDisposition.RECONCILIATION_REQUIRED);
            case PROCESSING -> claimProcessing(creation);
            case FAILED -> {
                // ponytail: only confirmed failures may retry; the locked transition replaces the
                // input snapshot before NEW is returned, preventing two callers from owning retries.
                creation.retry(
                        request.databaseMappingId(), request.templateSettingId(),
                        request.title(), clock);
                yield new NotionDocumentCreationClaim(
                        repository.saveAndFlush(creation), NotionDocumentClaimDisposition.NEW);
            }
        };
    }

    private NotionDocumentCreationClaim claimProcessing(NotionDocumentCreation creation) {
        if (creation.isProcessingLeaseActive(clock, PROCESSING_LEASE)) {
            return new NotionDocumentCreationClaim(
                    creation, NotionDocumentClaimDisposition.IN_PROGRESS);
        }
        // ponytail: an expired lease does not prove the provider failed; reconciliation blocks an
        // automatic retry that could duplicate a page created just before the worker disappeared.
        creation.requireReconciliation(NotionDocumentFailureCode.UNKNOWN_PROVIDER_ERROR, clock);
        return new NotionDocumentCreationClaim(
                repository.saveAndFlush(creation),
                NotionDocumentClaimDisposition.RECONCILIATION_REQUIRED);
    }

    /**
     * Locks a processing request and records its confirmed provider result.
     *
     * @param id durable creation identifier
     * @param pageId provider page identifier
     * @param url provider page URL
     * @return completed durable row
     */
    // ponytail: each callback gets its own short transaction so provider I/O remains outside the
    // lock boundary and late callbacks are checked against the latest terminal state.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public NotionDocumentCreation complete(Long id, String pageId, String url) {
        NotionDocumentCreation creation = requireById(id);
        creation.complete(pageId, url, clock);
        return repository.saveAndFlush(creation);
    }

    /**
     * Locks a processing request and records a confirmed, retryable failure.
     *
     * @param id durable creation identifier
     * @param code classified provider failure
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(Long id, NotionDocumentFailureCode code) {
        NotionDocumentCreation creation = requireById(id);
        creation.fail(code, clock);
        repository.saveAndFlush(creation);
    }

    /**
     * Locks a processing request and prevents retry until its ambiguous outcome is reconciled.
     *
     * @param id durable creation identifier
     * @param code failure explaining why the provider outcome is uncertain
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void requireReconciliation(Long id, NotionDocumentFailureCode code) {
        NotionDocumentCreation creation = requireById(id);
        creation.requireReconciliation(code, clock);
        repository.saveAndFlush(creation);
    }

    private NotionDocumentCreation requireById(Long id) {
        return repository.findByIdForUpdate(id)
                .orElseThrow(() -> new IllegalStateException("문서 생성 요청을 찾을 수 없습니다."));
    }
}
