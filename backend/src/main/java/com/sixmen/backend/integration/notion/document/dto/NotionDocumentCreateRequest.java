package com.sixmen.backend.integration.notion.document.dto;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import jakarta.validation.constraints.NotNull;

/**
 * Identifies the Workspace document category whose active database mapping and stored template
 * should be used for one idempotent creation request.
 *
 * @param purpose the required Workspace document purpose
 */
public record NotionDocumentCreateRequest(
        @NotNull NotionDatabasePurpose purpose
) {
}
