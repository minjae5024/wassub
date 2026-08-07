package com.sixmen.backend.integration.notion.document.service;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import java.util.Objects;

/** Immutable, normalized input shared by the non-transactional coordinator and transactional writer. */
record NotionDocumentClaimRequest(
        Long workspaceId,
        Long userId,
        NotionDatabasePurpose purpose,
        Long databaseMappingId,
        Long templateSettingId,
        String idempotencyKey,
        String title
) {
    NotionDocumentClaimRequest {
        workspaceId = requirePositive(workspaceId, "workspaceId");
        userId = requirePositive(userId, "userId");
        purpose = Objects.requireNonNull(purpose, "purpose는 필수입니다.");
        databaseMappingId = requirePositive(databaseMappingId, "databaseMappingId");
        templateSettingId = requirePositive(templateSettingId, "templateSettingId");
        idempotencyKey = requireText(idempotencyKey, 128, "idempotencyKey");
        title = requireText(title, 255, "title");
    }

    private static Long requirePositive(Long value, String field) {
        if (value == null || value <= 0) {
            throw new IllegalArgumentException(field + "는 양수여야 합니다.");
        }
        return value;
    }

    private static String requireText(String value, int maxLength, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + "는 비어 있을 수 없습니다.");
        }
        String normalized = value.trim();
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(field + " 길이는 " + maxLength + "자를 초과할 수 없습니다.");
        }
        return normalized;
    }
}
