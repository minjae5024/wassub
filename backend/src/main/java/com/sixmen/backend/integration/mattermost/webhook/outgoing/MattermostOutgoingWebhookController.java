package com.sixmen.backend.integration.mattermost.webhook.outgoing;

import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookRequest;
import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/mattermost/webhook/outgoing")
public class MattermostOutgoingWebhookController {

    private final MattermostOutgoingWebhookService outgoingWebhookService;

    public MattermostOutgoingWebhookController(MattermostOutgoingWebhookService outgoingWebhookService) {
        this.outgoingWebhookService = outgoingWebhookService;
    }

    @PostMapping
    public ResponseEntity<MattermostOutgoingWebhookResponse> handleTrigger(
            @RequestParam("token") String token,
            @RequestParam(value = "team_id", required = false) String teamId,
            @RequestParam(value = "team_domain", required = false) String teamDomain,
            @RequestParam(value = "channel_id", required = false) String channelId,
            @RequestParam(value = "channel_name", required = false) String channelName,
            @RequestParam(value = "timestamp", required = false) String timestamp,
            @RequestParam(value = "post_id", required = false) String postId,
            @RequestParam(value = "user_id", required = false) String userId,
            @RequestParam(value = "user_name", required = false) String userName,
            @RequestParam(value = "text", required = false) String text,
            @RequestParam(value = "trigger_word", required = false) String triggerWord
    ) {
        if (!outgoingWebhookService.isValidToken(token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        MattermostOutgoingWebhookResponse response = outgoingWebhookService.handleTrigger(
                new MattermostOutgoingWebhookRequest(
                        token, teamId, teamDomain, channelId, channelName, timestamp,
                        postId, userId, userName, text, triggerWord
                ));

        return ResponseEntity.ok(response);
    }
}
