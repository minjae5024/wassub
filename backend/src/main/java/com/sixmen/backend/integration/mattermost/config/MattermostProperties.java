package com.sixmen.backend.integration.mattermost.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.integration.mattermost")
public class MattermostProperties {

    private String baseUrl;
    private String incomingWebhookId;
    private String outgoingWebhookToken;
    private String slashCommandToken;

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

    public String getOutgoingWebhookToken() {
        return outgoingWebhookToken;
    }

    public void setOutgoingWebhookToken(String outgoingWebhookToken) {
        this.outgoingWebhookToken = outgoingWebhookToken;
    }

    public String getSlashCommandToken() {
        return slashCommandToken;
    }

    public void setSlashCommandToken(String slashCommandToken) {
        this.slashCommandToken = slashCommandToken;
    }
}
