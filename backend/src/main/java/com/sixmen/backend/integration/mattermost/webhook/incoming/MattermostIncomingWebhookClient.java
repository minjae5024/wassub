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

    /** 설정값(app.integration.mattermost.incoming-webhook-id)의 기본 webhook으로 보낸다. */
    public void send(MattermostMessagePayload payload) {
        send(properties.getIncomingWebhookId(), payload);
    }

    // Why: MR 알림은 워크스페이스별 채널로 나가야 해서 webhook ID를 호출자가 정한다 —
    // 전체공지 채널에 시드된 incoming webhook ID를 복호화해 넘겨받는다
    // (MattermostTeamChannelService.decryptedGlobalIncomingWebhookId).
    public void send(String webhookId, MattermostMessagePayload payload) {
        mattermostRestClient.post()
                .uri("hooks/" + webhookId)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }
}
