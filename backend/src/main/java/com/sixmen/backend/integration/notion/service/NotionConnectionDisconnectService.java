package com.sixmen.backend.integration.notion.service;

import static com.sixmen.backend.integration.notion.security.NotionTokenPurpose.ACCESS_TOKEN;

import com.sixmen.backend.integration.notion.client.NotionTokenRevokeClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeException;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeFailure;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import java.util.Objects;

public class NotionConnectionDisconnectService {

    private final NotionConnectionDisconnectTransactionService transactionService;
    private final NotionTokenCipher cipher;
    private final NotionTokenRevokeClient client;

    public NotionConnectionDisconnectService(
            NotionConnectionDisconnectTransactionService transactionService,
            NotionTokenCipher cipher,
            NotionTokenRevokeClient client
    ) {
        this.transactionService = Objects.requireNonNull(transactionService, "transactionService");
        this.cipher = Objects.requireNonNull(cipher, "cipher");
        this.client = Objects.requireNonNull(client, "client");
    }

    public NotionConnectionDisconnectOutcome disconnect(Long serviceUserId) {
        requirePositiveServiceUserId(serviceUserId);
        NotionConnectionDisconnectTransactionService.DisconnectPreparation preparation =
                transactionService.prepare(serviceUserId);
        if (preparation.isAlreadyDisconnected()) {
            return NotionConnectionDisconnectOutcome.ALREADY_DISCONNECTED;
        }
        if (preparation.isDeleteOnly()) {
            transactionService.deleteRevokedConnection(serviceUserId);
            return NotionConnectionDisconnectOutcome.DISCONNECTED;
        }

        String accessToken = decryptAccessToken(preparation.accessTokenCiphertext());
        try {
            client.revoke(accessToken);
        } catch (NotionTokenRevokeException exception) {
            if (exception.failure() != NotionTokenRevokeFailure.TOKEN_REJECTED) {
                throw exception;
            }
        }
        transactionService.markRevoked(serviceUserId);
        transactionService.deleteRevokedConnection(serviceUserId);
        return NotionConnectionDisconnectOutcome.DISCONNECTED;
    }

    private String decryptAccessToken(String accessTokenCiphertext) {
        try {
            return cipher.decrypt(accessTokenCiphertext, ACCESS_TOKEN);
        } catch (IllegalArgumentException exception) {
            throw new NotionConnectionDisconnectException();
        }
    }

    private static void requirePositiveServiceUserId(Long serviceUserId) {
        if (serviceUserId == null || serviceUserId <= 0) {
            throw new IllegalArgumentException("serviceUserId must be positive");
        }
    }
}
