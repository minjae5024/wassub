package com.sixmen.backend.integration.mattermost.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.integration.mattermost")
public class MattermostProperties {

    private String baseUrl;
    private String incomingWebhookId;
    private List<String> outgoingWebhookTokens = List.of();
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

    public List<String> getOutgoingWebhookTokens() {
        return outgoingWebhookTokens;
    }

    public void setOutgoingWebhookTokens(List<String> outgoingWebhookTokens) {
        this.outgoingWebhookTokens = outgoingWebhookTokens;
    }

    public String getSlashCommandToken() {
        return slashCommandToken;
    }

    public void setSlashCommandToken(String slashCommandToken) {
        this.slashCommandToken = slashCommandToken;
    }
}
