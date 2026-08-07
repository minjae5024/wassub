package com.sixmen.backend.integration.notion.document.service;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreation;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentFailureCode;
import com.sixmen.backend.integration.notion.document.repository.NotionDocumentCreationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Coordinates idempotency decisions without opening a transaction around writer calls.
 *
 * <p>Callers perform provider work only after this coordinator returns {@code NEW}, then return to a
 * writer method to persist the outcome. Consequently no remote API call is enclosed by a database
 * transaction from this boundary.
 */
@Service
@RequiredArgsConstructor
public class NotionDocumentCreationStateService {
    private final NotionDocumentCreationRepository repository;
    private final NotionDocumentCreationStateWriter writer;

    /**
     * Claims a normalized idempotency key or classifies the row already owning it.
     *
     * @return a claim telling the caller whether to execute, replay, wait, reconcile or reject
     */
    public NotionDocumentCreationClaim claim(
            Long workspaceId,
            Long userId,
            NotionDatabasePurpose purpose,
            Long databaseMappingId,
            Long templateSettingId,
            String idempotencyKey,
            String title
    ) {
        String normalizedKey = normalizeKey(idempotencyKey);
        NotionDocumentClaimRequest request = new NotionDocumentClaimRequest(
                workspaceId, userId, purpose, databaseMappingId,
                templateSettingId, normalizedKey, title);
        if (repository.findByWorkspaceIdAndIdempotencyKey(
                request.workspaceId(), request.idempotencyKey()).isPresent()) {
            return writer.claimExisting(request);
        }
        try {
            return writer.createNew(request);
        } catch (DataIntegrityViolationException duplicate) {
            // ponytail: createNew's REQUIRES_NEW proxy has already completed its rollback-only
            // transaction before this catch runs, so claimExisting can safely start a fresh lock/read.
            return writer.claimExisting(request);
        }
    }

    /** Delegates a confirmed provider success to an independent locked writer transaction. */
    public NotionDocumentCreation complete(Long id, String pageId, String url) {
        return writer.complete(id, pageId, url);
    }

    /** Delegates a confirmed provider failure to an independent locked writer transaction. */
    public void fail(Long id, NotionDocumentFailureCode code) {
        writer.fail(id, code);
    }

    /** Delegates an ambiguous provider outcome to an independent locked writer transaction. */
    public void requireReconciliation(Long id, NotionDocumentFailureCode code) {
        writer.requireReconciliation(id, code);
    }

    private static String normalizeKey(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key는 비어 있을 수 없습니다.");
        }
        String normalized = value.trim();
        if (normalized.length() > 128) {
            throw new IllegalArgumentException("Idempotency-Key는 128자를 초과할 수 없습니다.");
        }
        return normalized;
    }
}
