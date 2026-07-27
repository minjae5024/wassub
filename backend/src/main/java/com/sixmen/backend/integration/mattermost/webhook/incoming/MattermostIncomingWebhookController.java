package com.sixmen.backend.integration.mattermost.webhook.incoming;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.mattermost.webhook.incoming.dto.MattermostIncomingWebhookRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/mattermost/webhook/incoming")
public class MattermostIncomingWebhookController {

    private final MattermostIncomingWebhookService incomingWebhookService;

    public MattermostIncomingWebhookController(MattermostIncomingWebhookService incomingWebhookService) {
        this.incomingWebhookService = incomingWebhookService;
    }

    @PostMapping("/messages")
    public ResponseEntity<ApiResponse<Void>> sendMessage(@Valid @RequestBody MattermostIncomingWebhookRequest request) {
        incomingWebhookService.sendMessage(request);
        return ResponseEntity.ok(ApiResponse.empty());
    }
}
