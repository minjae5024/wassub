package com.sixmen.backend.integration.mattermost.webhook.incoming;

import com.sixmen.backend.integration.mattermost.webhook.incoming.dto.MattermostIncomingWebhookRequest;
import com.sixmen.backend.integration.mattermost.webhook.incoming.dto.MattermostMessagePayload;
import org.springframework.stereotype.Service;

@Service
public class MattermostIncomingWebhookService {

    private final MattermostIncomingWebhookClient incomingWebhookClient;

    public MattermostIncomingWebhookService(MattermostIncomingWebhookClient incomingWebhookClient) {
        this.incomingWebhookClient = incomingWebhookClient;
    }

    public void sendMessage(MattermostIncomingWebhookRequest request) {
        incomingWebhookClient.send(new MattermostMessagePayload(request.text()));
    }
}
