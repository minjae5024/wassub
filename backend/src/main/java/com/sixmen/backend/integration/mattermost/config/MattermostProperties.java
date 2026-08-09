package com.sixmen.backend.integration.mattermost.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * outgoing webhook·슬래시커맨드 토큰은 {@code mattermost_team_channels}(DB)로 이관되어
 * 여기 없다 — {@link com.sixmen.backend.integration.mattermost.team.service.MattermostTeamChannelService}
 * 참조. 시드용 원문 값은 {@link com.sixmen.backend.integration.mattermost.team.config.MattermostChannelSeedProperties}.
 */
@Component
@ConfigurationProperties(prefix = "app.integration.mattermost")
public class MattermostProperties {

    private String baseUrl;
    private String incomingWebhookId;

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getIncomingWebhookId() {
        return incomingWebhookId;
    }

    public void setIncomingWebhookId(String incomingWebhookId) {
        this.incomingWebhookId = incomingWebhookId;
    }
}
