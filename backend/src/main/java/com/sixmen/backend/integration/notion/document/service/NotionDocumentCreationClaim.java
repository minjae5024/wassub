package com.sixmen.backend.integration.notion.document.service;

import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreation;

/** The durable creation row and the action the caller should take for it. */
public record NotionDocumentCreationClaim(
        NotionDocumentCreation creation,
        NotionDocumentClaimDisposition disposition
) {
}
