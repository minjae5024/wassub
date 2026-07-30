package com.sixmen.backend.integration.gitlab.webhook;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookPayload;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt.Outcome;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;

@Slf4j
@Service
public class GitLabWebhookReceiver {
    private static final String INSTANCE_ID = "lab.ssafy.com";
    private final ObjectMapper objectMapper;
    private final WorkspaceToolConnectionRepository connectionRepository;
    private final GitLabWebhookDeduplicator deduplicator;
    private final String webhookSecret;

    public GitLabWebhookReceiver(
            ObjectMapper objectMapper,
            WorkspaceToolConnectionRepository connectionRepository,
            GitLabWebhookDeduplicator deduplicator,
            @Value("${app.integration.gitlab.webhook.secret:}") String webhookSecret
    ) {
        this.objectMapper = objectMapper;
        this.connectionRepository = connectionRepository;
        this.deduplicator = deduplicator;
        this.webhookSecret = webhookSecret;
    }

    public GitLabWebhookReceipt receive(String event, String providedSecret, String webhookId, String rawPayload) {
        log.info("GitLab webhook raw payload: event={}, webhookId={}, payload={}", event, webhookId, rawPayload);
        if (!secretsEqual(providedSecret)) {
            return logged(receipt(Outcome.INVALID_SECRET, event, webhookId, null, null, null, null, null));
        }
        GitLabWebhookPayload payload;
        try {
            payload = objectMapper.readValue(rawPayload, GitLabWebhookPayload.class);
        } catch (Exception exception) {
            return logged(receipt(Outcome.INVALID_PAYLOAD, event, webhookId, null, null, null, null, null));
        }
        Long projectId = payload.resolvedProjectId();
        if (projectId == null) return logged(receipt(Outcome.INVALID_PAYLOAD, event, webhookId, null, null, null, null, null));
        if (!"Push Hook".equals(event) && !"Merge Request Hook".equals(event)) {
            return logged(receipt(Outcome.IGNORED_EVENT, event, webhookId, projectId, null, null, null, null));
        }
        WorkspaceToolConnection connection = connectionRepository
                .findByProviderAndInstanceIdAndExternalProjectId(ToolProvider.GITLAB, INSTANCE_ID, projectId.toString())
                .orElse(null);
        if (connection == null) return logged(receipt(Outcome.UNKNOWN_PROJECT, event, webhookId, projectId, null, null, null, null));
        String deliveryKey = webhookId == null || webhookId.isBlank() ? hash(event + ":" + rawPayload) : webhookId;
        GitLabWebhookReceipt receipt = event.equals("Push Hook")
                ? receipt(deduplicator.markFirst(deliveryKey) ? Outcome.ACCEPTED : Outcome.DUPLICATE, event, webhookId,
                        projectId, connection.getWorkspaceId(), payload.ref(), null, null)
                : receipt(deduplicator.markFirst(deliveryKey) ? Outcome.ACCEPTED : Outcome.DUPLICATE, event, webhookId,
                        projectId, connection.getWorkspaceId(), null,
                        payload.objectAttributes() == null ? null : payload.objectAttributes().iid(),
                        payload.objectAttributes() == null ? null : payload.objectAttributes().action());
        return logged(receipt);
    }

    private boolean secretsEqual(String provided) {
        return provided != null && !webhookSecret.isBlank()
                && MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8),
                webhookSecret.getBytes(StandardCharsets.UTF_8));
    }

    private String hash(String source) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private GitLabWebhookReceipt receipt(Outcome outcome, String event, String webhookId, Long projectId, Long workspaceId,
                                         String ref, Long mrIid, String action) {
        return new GitLabWebhookReceipt(outcome, event, webhookId, projectId, workspaceId, ref, mrIid, action);
    }

    private GitLabWebhookReceipt logged(GitLabWebhookReceipt receipt) {
        String message = "GitLab webhook received: outcome={}, event={}, webhookId={}, projectId={}, workspaceId={}, ref={}, mrIid={}, action={}";
        if (receipt.outcome() == Outcome.ACCEPTED || receipt.outcome() == Outcome.DUPLICATE || receipt.outcome() == Outcome.IGNORED_EVENT) {
            log.info(message, receipt.outcome().name().toLowerCase(), receipt.event(), receipt.webhookId(), receipt.projectId(), receipt.workspaceId(), receipt.ref(), receipt.mrIid(), receipt.action());
        } else {
            log.warn(message, receipt.outcome().name().toLowerCase(), receipt.event(), receipt.webhookId(), receipt.projectId(), receipt.workspaceId(), receipt.ref(), receipt.mrIid(), receipt.action());
        }
        return receipt;
    }
}
