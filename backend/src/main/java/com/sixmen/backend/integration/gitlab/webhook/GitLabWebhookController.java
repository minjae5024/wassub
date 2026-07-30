package com.sixmen.backend.integration.gitlab.webhook;

import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/gitlab/webhooks")
public class GitLabWebhookController {
    private final GitLabWebhookReceiver receiver;

    @PostMapping
    public ResponseEntity<Void> receive(
            @RequestHeader(value = "X-Gitlab-Event", required = false) String event,
            @RequestHeader(value = "X-Gitlab-Token", required = false) String secret,
            @RequestHeader(value = "X-Gitlab-Webhook-UUID", required = false) String webhookId,
            @RequestBody(required = false) String payload
    ) {
        return switch (receiver.receive(event, secret, webhookId, payload).outcome()) {
            case ACCEPTED, DUPLICATE, IGNORED_EVENT -> ResponseEntity.noContent().build();
            case INVALID_PAYLOAD -> ResponseEntity.badRequest().build();
            case INVALID_SECRET -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            case UNKNOWN_PROJECT -> ResponseEntity.notFound().build();
        };
    }
}
