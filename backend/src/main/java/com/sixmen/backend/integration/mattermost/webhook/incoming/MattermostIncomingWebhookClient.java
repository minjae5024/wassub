package com.sixmen.backend.integration.mattermost.webhook.incoming;

import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.webhook.incoming.dto.MattermostMessagePayload;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class MattermostIncomingWebhookClient {

    private final RestClient mattermostRestClient;
    private final MattermostProperties properties;

    public MattermostIncomingWebhookClient(RestClient mattermostRestClient, MattermostProperties properties) {
        this.mattermostRestClient = mattermostRestClient;
        this.properties = properties;
    }

    public void send(MattermostMessagePayload payload) {
        mattermostRestClient.post()
                .uri("hooks/" + properties.getIncomingWebhookId())
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }
}
