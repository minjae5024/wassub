package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.domain.NotionConnectionStatus;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import java.time.Clock;
import java.util.Objects;
import org.springframework.transaction.annotation.Transactional;

public class NotionConnectionDisconnectTransactionService {

    private final NotionConnectionRepository repository;
    private final NotionWorkspaceResourceResetService resourceResetService;
    private final Clock clock;

    public NotionConnectionDisconnectTransactionService(
            NotionConnectionRepository repository,
            NotionWorkspaceResourceResetService resourceResetService,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.resourceResetService = Objects.requireNonNull(resourceResetService, "resourceResetService");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Transactional
    public DisconnectPreparation prepare(Long serviceWorkspaceId) {
        NotionConnection connection = findLockedConnection(serviceWorkspaceId);
        if (connection == null) {
            return DisconnectPreparation.alreadyDisconnected();
        }
        if (connection.getStatus() == NotionConnectionStatus.REVOKED_PENDING_DELETE) {
            return DisconnectPreparation.deleteOnly();
        }
        connection.beginDisconnect(clock.instant());
        return DisconnectPreparation.revokeRequired(connection.getAccessTokenCiphertext());
    }

    @Transactional
    public void markRevoked(Long serviceWorkspaceId) {
        NotionConnection connection = findLockedConnection(serviceWorkspaceId);
        if (connection == null || connection.getStatus() == NotionConnectionStatus.REVOKED_PENDING_DELETE) {
            return;
        }
        connection.markRevoked(clock.instant());
    }

    @Transactional
    public void deleteRevokedConnection(Long serviceWorkspaceId) {
        NotionConnection connection = findLockedConnection(serviceWorkspaceId);
        if (connection == null) {
            return;
        }
        if (connection.getStatus() != NotionConnectionStatus.REVOKED_PENDING_DELETE) {
            throw new IllegalStateException("Only a revoked connection can be deleted");
        }
        resourceResetService.reset(serviceWorkspaceId);
        repository.delete(connection);
    }

    private NotionConnection findLockedConnection(Long serviceWorkspaceId) {
        return repository.findByServiceWorkspaceIdForUpdate(serviceWorkspaceId).orElse(null);
    }

    public record DisconnectPreparation(Kind kind, String accessTokenCiphertext) {
        public enum Kind { ALREADY_DISCONNECTED, REVOKE_REQUIRED, DELETE_ONLY }

        public static DisconnectPreparation alreadyDisconnected() {
            return new DisconnectPreparation(Kind.ALREADY_DISCONNECTED, null);
        }

        public static DisconnectPreparation revokeRequired(String accessTokenCiphertext) {
            return new DisconnectPreparation(Kind.REVOKE_REQUIRED, accessTokenCiphertext);
        }

        public static DisconnectPreparation deleteOnly() {
            return new DisconnectPreparation(Kind.DELETE_ONLY, null);
        }

        public boolean isAlreadyDisconnected() {
            return kind == Kind.ALREADY_DISCONNECTED;
        }

        public boolean isDeleteOnly() {
            return kind == Kind.DELETE_ONLY;
        }
    }
}
