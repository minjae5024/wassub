package com.sixmen.backend.integration.notion.document.domain;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Durable idempotency record for a Notion page creation attempt.
 *
 * <p>The input references are snapshots, rather than live associations: provider work can finish after
 * mappings and templates have changed, so later handling must know exactly what was sent.
 */
@Entity
@Table(
        name = "notion_document_creations",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_notion_document_creation_workspace_key",
                columnNames = {"workspace_id", "idempotency_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotionDocumentCreation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    @Column(name = "requested_by_user_id", nullable = false)
    private Long requestedByUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 64)
    private NotionDatabasePurpose purpose;

    @Column(name = "database_mapping_id", nullable = false)
    private Long databaseMappingId;

    @Column(name = "template_setting_id", nullable = false)
    private Long templateSettingId;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(nullable = false, length = 255)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 64)
    private NotionDocumentCreationStatus status;

    @Column(name = "notion_page_id", length = 255)
    private String notionPageId;

    @Column(length = 2048)
    private String url;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_code", length = 64)
    private NotionDocumentFailureCode failureCode;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    /** Starts the one row which represents a caller's idempotent request. */
    public static NotionDocumentCreation start(
            Long workspaceId,
            Long requestedByUserId,
            NotionDatabasePurpose purpose,
            Long databaseMappingId,
            Long templateSettingId,
            String idempotencyKey,
            String title,
            Clock clock) {
        NotionDocumentCreation creation = new NotionDocumentCreation();
        creation.workspaceId = required(workspaceId, "workspaceId");
        creation.requestedByUserId = required(requestedByUserId, "requestedByUserId");
        creation.purpose = required(purpose, "purpose");
        creation.databaseMappingId = required(databaseMappingId, "databaseMappingId");
        creation.templateSettingId = required(templateSettingId, "templateSettingId");
        creation.idempotencyKey = required(idempotencyKey, "idempotencyKey");
        creation.title = required(title, "title");
        creation.status = NotionDocumentCreationStatus.PROCESSING;
        creation.createdAt = now(clock);
        creation.updatedAt = creation.createdAt;
        return creation;
    }

    /** Records a confirmed provider result and irreversibly completes the request. */
    public void complete(String pageId, String url, Clock clock) {
        requireProcessing();
        this.notionPageId = required(pageId, "pageId");
        this.url = required(url, "url");
        this.status = NotionDocumentCreationStatus.COMPLETED;
        this.updatedAt = now(clock);
    }

    /** Records a confirmed failure which is eligible for an explicitly requested retry. */
    public void fail(NotionDocumentFailureCode failureCode, Clock clock) {
        requireProcessing();
        this.failureCode = required(failureCode, "failureCode");
        this.status = NotionDocumentCreationStatus.FAILED;
        this.updatedAt = now(clock);
    }

    /**
     * Stops automatic processing when the provider outcome cannot be safely inferred.
     *
     * <p>Unlike a normal failure, reconciliation prevents retry from producing a second remote page.
     */
    public void requireReconciliation(NotionDocumentFailureCode failureCode, Clock clock) {
        requireProcessing();
        this.failureCode = required(failureCode, "failureCode");
        this.status = NotionDocumentCreationStatus.RECONCILIATION_REQUIRED;
        this.updatedAt = now(clock);
    }

    /**
     * Reopens only confirmed failures with the latest input snapshot.
     *
     * <p>Clearing the previous outcome is required so a subsequent provider response cannot be confused
     * with the failed attempt it replaces.
     */
    public void retry(Long databaseMappingId, Long templateSettingId, String title, Clock clock) {
        if (status != NotionDocumentCreationStatus.FAILED) {
            throw new IllegalStateException("Only FAILED creation can retry.");
        }
        this.databaseMappingId = required(databaseMappingId, "databaseMappingId");
        this.templateSettingId = required(templateSettingId, "templateSettingId");
        this.title = required(title, "title");
        this.notionPageId = null;
        this.url = null;
        this.failureCode = null;
        this.status = NotionDocumentCreationStatus.PROCESSING;
        this.updatedAt = now(clock);
    }

    /**
     * Returns whether a PROCESSING request still owns its execution lease.
     *
     * <p>The exact boundary remains active; only time strictly after it is expired, avoiding a race in
     * which two callers disagree over the handoff instant.
     */
    public boolean isProcessingLeaseActive(Clock clock, Duration lease) {
        if (status != NotionDocumentCreationStatus.PROCESSING) {
            return false;
        }
        return !now(clock).isAfter(updatedAt.plus(required(lease, "lease")));
    }

    // ponytail: terminal outcomes must reject late external callbacks so a delayed result cannot rewrite
    // a request that another transaction has already conclusively handled.
    private void requireProcessing() {
        if (status != NotionDocumentCreationStatus.PROCESSING) {
            throw new IllegalStateException("Only PROCESSING creation can transition.");
        }
    }

    private static <T> T required(T value, String name) {
        return Objects.requireNonNull(value, name + " is required");
    }

    private static Instant now(Clock clock) {
        return required(clock, "clock").instant();
    }
}
