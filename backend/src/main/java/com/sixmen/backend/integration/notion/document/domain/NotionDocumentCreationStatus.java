package com.sixmen.backend.integration.notion.document.domain;

/** Lifecycle states for one idempotent Notion document creation request. */
public enum NotionDocumentCreationStatus {
    PROCESSING,
    COMPLETED,
    FAILED,
    RECONCILIATION_REQUIRED
}
