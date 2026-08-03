package com.sixmen.backend.integration.notion.document.service;

import com.sixmen.backend.global.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Exposes only an approved HTTP status and user-safe document creation message at the HTTP error
 * boundary. Provider and runtime causes are deliberately excluded because the global 5xx handler
 * logs business exceptions with their complete cause chain; the durable creation row retains the
 * corresponding safe failure code for diagnosis and reconciliation.
 */
public final class NotionDocumentCreationException extends BusinessException {

    /** Creates a business error for a provider-independent creation conflict or precondition. */
    public NotionDocumentCreationException(HttpStatus status, String message) {
        super(status, message);
    }
}
