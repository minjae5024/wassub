package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.domain.NotionConnectionStatus;
import java.time.Instant;
import java.util.Objects;

public record NotionConnectionInfo(
        boolean connected,
        NotionConnectionStatus status,
        String workspaceId,
        String workspaceName,
        String workspaceIcon,
        Instant connectedAt,
        Instant updatedAt
) {

    public static NotionConnectionInfo notConnected() {
        return new NotionConnectionInfo(false, null, null, null, null, null, null);
    }

    public static NotionConnectionInfo connected(NotionConnection connection) {
        Objects.requireNonNull(connection, "connection must not be null");
        return new NotionConnectionInfo(
                true,
                connection.getStatus(),
                connection.getWorkspaceId(),
                connection.getWorkspaceName(),
                connection.getWorkspaceIcon(),
                connection.getCreatedAt(),
                connection.getUpdatedAt()
        );
    }
}
