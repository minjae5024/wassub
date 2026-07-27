package com.sixmen.backend.integration.mattermost.webhook.outgoing;

import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class MattermostOutgoingWebhookService {

    private final MattermostProperties mattermostProperties;

    public MattermostOutgoingWebhookService(MattermostProperties mattermostProperties) {
        this.mattermostProperties = mattermostProperties;
    }

    public boolean isValidToken(String token) {
        byte[] expected = mattermostProperties.getOutgoingWebhookToken().getBytes(StandardCharsets.UTF_8);
        byte[] actual = (token == null ? "" : token).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    public void handleTrigger(MattermostOutgoingWebhookRequest request) {
        log.info("Mattermost outgoing webhook triggered: triggerWord={}, channelId={}, userName={}",
                request.triggerWord(), request.channelId(), request.userName());
    }
}
