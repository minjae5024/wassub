package com.sixmen.backend.integration.mattermost.webhook.incoming;

import static org.mockito.Mockito.verify;

import com.sixmen.backend.integration.mattermost.webhook.incoming.dto.MattermostIncomingWebhookRequest;
import com.sixmen.backend.integration.mattermost.webhook.incoming.dto.MattermostMessagePayload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MattermostIncomingWebhookServiceTest {

    @Mock
    private MattermostIncomingWebhookClient incomingWebhookClient;

    @Test
    void sendMessage_forwardsRequestTextToClient() {
        MattermostIncomingWebhookService service = new MattermostIncomingWebhookService(incomingWebhookClient);

        service.sendMessage(new MattermostIncomingWebhookRequest("첫 번째 메시지"));

        verify(incomingWebhookClient).send(new MattermostMessagePayload("첫 번째 메시지"));
    }
}
