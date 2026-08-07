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
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Gitlab-Webhook-UUID", required = false) String webhookId,
            @RequestBody(required = false) String payload
    ) {
        return switch (receiver.receive(event, secret, idempotencyKey, webhookId, payload).outcome()) {
            case ACCEPTED, DUPLICATE, IGNORED_EVENT -> ResponseEntity.noContent().build();
            case INVALID_PAYLOAD -> ResponseEntity.badRequest().build();
            // Why: UNKNOWN_PROJECT를 404로 구분해 주면 인증 없는 누구나 projectId를 바꿔 가며 어느
            // 프로젝트가 연결돼 있는지 알아낼 수 있다. 두 실패를 같은 응답으로 통일한다.
            case INVALID_SECRET, UNKNOWN_PROJECT -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        };
    }
}
