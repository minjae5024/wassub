package com.sixmen.backend.integration.notion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.domain.NotionConnectionStatus;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotionConnectionDisconnectTransactionServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-28T12:00:00Z");

    @Mock private NotionConnectionRepository repository;
    @Mock private NotionWorkspaceResourceResetService resourceResetService;

    private NotionConnectionDisconnectTransactionService service;

    @BeforeEach
    void setUp() {
        service = new NotionConnectionDisconnectTransactionService(
                repository, resourceResetService, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void preparesActiveConnectionForRevoke() {
        NotionConnection connection = connection();
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));

        var preparation = service.prepare(7L);

        assertThat(preparation.kind()).isEqualTo(
                NotionConnectionDisconnectTransactionService.DisconnectPreparation.Kind.REVOKE_REQUIRED);
        assertThat(preparation.accessTokenCiphertext()).isEqualTo("access-cipher");
        assertThat(connection.getStatus()).isEqualTo(NotionConnectionStatus.DISCONNECTING);
    }

    @Test
    void returnsDeleteOnlyForRevokedConnection() {
        NotionConnection connection = connection();
        connection.beginDisconnect(NOW);
        connection.markRevoked(NOW);
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));

        assertThat(service.prepare(7L).isDeleteOnly()).isTrue();
    }

    @Test
    void markRevokedIsIdempotentAfterAnotherCallerCompletesIt() {
        NotionConnection connection = connection();
        connection.beginDisconnect(NOW);
        connection.markRevoked(NOW);
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));

        service.markRevoked(7L);

        assertThat(connection.getStatus()).isEqualTo(NotionConnectionStatus.REVOKED_PENDING_DELETE);
    }

    @Test
    void markRevokedIsIdempotentAfterAnotherCallerDeletesIt() {
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.empty());

        service.markRevoked(7L);

        verify(repository, never()).delete(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void deleteRevokedConnectionIsIdempotentWhenAlreadyMissing() {
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.empty());

        service.deleteRevokedConnection(7L);

        verify(repository, never()).delete(org.mockito.ArgumentMatchers.any());
        verifyNoInteractions(resourceResetService);
    }

    @Test
    void deletesRevokedConnection() {
        NotionConnection connection = connection();
        connection.beginDisconnect(NOW);
        connection.markRevoked(NOW);
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));

        service.deleteRevokedConnection(7L);

        var order = inOrder(resourceResetService, repository);
        order.verify(resourceResetService).reset(7L);
        order.verify(repository).delete(connection);
    }

    private NotionConnection connection() {
        return NotionConnection.create(7L, "workspace", null, null, "bot", "owner", "bearer",
                "access-cipher", null, null, NOW.minusSeconds(60));
    }
}
