package com.sixmen.backend.integration.notion.service;

import static com.sixmen.backend.integration.notion.security.NotionTokenPurpose.ACCESS_TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.client.NotionTokenRevokeClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeException;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeFailure;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotionConnectionDisconnectServiceTest {

    @Mock private NotionConnectionDisconnectTransactionService transactionService;
    @Mock private NotionTokenCipher cipher;
    @Mock private NotionTokenRevokeClient client;

    private NotionConnectionDisconnectService service;

    @BeforeEach
    void setUp() {
        service = new NotionConnectionDisconnectService(transactionService, cipher, client);
    }

    @Test
    void returnsAlreadyDisconnectedWithoutTouchingToken() {
        when(transactionService.prepare(7L)).thenReturn(
                NotionConnectionDisconnectTransactionService.DisconnectPreparation.alreadyDisconnected());

        assertThat(service.disconnect(7L)).isEqualTo(NotionConnectionDisconnectOutcome.ALREADY_DISCONNECTED);

        verifyNoInteractions(cipher, client);
    }

    @Test
    void revokesThenRecordsCompletionThenDeletes() {
        when(transactionService.prepare(7L)).thenReturn(revokeRequired());
        when(cipher.decrypt("access-cipher", ACCESS_TOKEN)).thenReturn("access-token");

        assertThat(service.disconnect(7L)).isEqualTo(NotionConnectionDisconnectOutcome.DISCONNECTED);

        InOrder inOrder = inOrder(transactionService, cipher, client);
        inOrder.verify(cipher).decrypt("access-cipher", ACCESS_TOKEN);
        inOrder.verify(client).revoke("access-token");
        inOrder.verify(transactionService).markRevoked(7L);
        inOrder.verify(transactionService).deleteRevokedConnection(7L);
    }

    @Test
    void deletesRevokedPendingDeleteConnectionWithoutDecryptingOrRevoking() {
        when(transactionService.prepare(7L)).thenReturn(
                NotionConnectionDisconnectTransactionService.DisconnectPreparation.deleteOnly());

        assertThat(service.disconnect(7L)).isEqualTo(NotionConnectionDisconnectOutcome.DISCONNECTED);

        verify(transactionService).deleteRevokedConnection(7L);
        verifyNoInteractions(cipher, client);
    }

    @Test
    void leavesConnectionAndDependentResourcesWhenProviderFails() {
        NotionTokenRevokeException failure = new NotionTokenRevokeException(
                NotionTokenRevokeFailure.PROVIDER_UNAVAILABLE);
        when(transactionService.prepare(7L)).thenReturn(revokeRequired());
        when(cipher.decrypt("access-cipher", ACCESS_TOKEN)).thenReturn("access-token");
        doThrow(failure).when(client).revoke("access-token");

        assertThatThrownBy(() -> service.disconnect(7L)).isSameAs(failure);

        verify(transactionService, never()).markRevoked(7L);
        verify(transactionService, never()).deleteRevokedConnection(7L);
    }

    @Test
    void treatsRejectedTokenAsRevoked() {
        when(transactionService.prepare(7L)).thenReturn(revokeRequired());
        when(cipher.decrypt("access-cipher", ACCESS_TOKEN)).thenReturn("access-token");
        doThrow(new NotionTokenRevokeException(NotionTokenRevokeFailure.TOKEN_REJECTED))
                .when(client).revoke("access-token");

        assertThat(service.disconnect(7L)).isEqualTo(NotionConnectionDisconnectOutcome.DISCONNECTED);

        verify(transactionService).markRevoked(7L);
        verify(transactionService).deleteRevokedConnection(7L);
    }

    private NotionConnectionDisconnectTransactionService.DisconnectPreparation revokeRequired() {
        return NotionConnectionDisconnectTransactionService.DisconnectPreparation.revokeRequired("access-cipher");
    }
}
