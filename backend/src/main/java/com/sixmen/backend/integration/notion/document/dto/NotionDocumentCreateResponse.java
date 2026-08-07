package com.sixmen.backend.integration.notion.document.dto;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreation;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreationStatus;

/**
 * Returns the durable result associated with an idempotency key, independently of whether the
 * current call performed the provider request or replayed a previously completed one.
 *
 * @param creationId durable creation record identifier
 * @param purpose document category captured by the request
 * @param title date-qualified title sent to Notion
 * @param status durable terminal creation status
 * @param notionPageId provider page identifier when creation completed
 * @param url provider page URL when creation completed
 * @param replayed whether this response came from an already completed idempotency record
 */
public record NotionDocumentCreateResponse(
        Long creationId,
        NotionDatabasePurpose purpose,
        String title,
        NotionDocumentCreationStatus status,
        String notionPageId,
        String url,
        boolean replayed
) {

    /** Builds a response after the provider success has been durably finalized. */
    public static NotionDocumentCreateResponse completed(NotionDocumentCreation creation) {
        return from(creation, false);
    }

    /** Reconstructs the original completed response without issuing another provider request. */
    public static NotionDocumentCreateResponse replayed(NotionDocumentCreation creation) {
        return from(creation, true);
    }

    private static NotionDocumentCreateResponse from(
            NotionDocumentCreation creation,
            boolean replayed
    ) {
        return new NotionDocumentCreateResponse(
                creation.getId(),
                creation.getPurpose(),
                creation.getTitle(),
                creation.getStatus(),
                creation.getNotionPageId(),
                creation.getUrl(),
                replayed);
    }
}
