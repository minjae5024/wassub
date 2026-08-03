package com.sixmen.backend.integration.notion.document.service;

/** Caller-visible result of attempting to own an idempotent document creation request. */
public enum NotionDocumentClaimDisposition {
    NEW,
    REPLAYED,
    IN_PROGRESS,
    RECONCILIATION_REQUIRED,
    REQUEST_CONFLICT
}
