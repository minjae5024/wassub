package com.sixmen.backend.integration.notion.controller;

import com.sixmen.backend.integration.notion.domain.NotionConnectionStatus;
import com.sixmen.backend.integration.notion.service.NotionConnectionInfo;
import java.time.Instant;
import java.util.Objects;

public record NotionConnectionResponse(
        boolean connected,
        NotionConnectionStatus status,
        String workspaceId,
        String workspaceName,
        String workspaceIcon,
        Instant connectedAt,
        Instant updatedAt
) {

    public static NotionConnectionResponse from(NotionConnectionInfo info) {
        Objects.requireNonNull(info, "info must not be null");
        return new NotionConnectionResponse(
                info.connected(),
                info.status(),
                info.workspaceId(),
                info.workspaceName(),
                info.workspaceIcon(),
                info.connectedAt(),
                info.updatedAt()
        );
    }
}
