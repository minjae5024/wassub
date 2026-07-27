package com.sixmen.backend.integration.mattermost.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.integration.mattermost")
public class MattermostProperties {

    private String baseUrl;
    private String incomingWebhookId;
    private String outgoingWebhookToken;
    private String slashCommandToken;
    private String botUsername;
    private List<String> allowedChannelNames;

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

    public String getBotUsername() {
        return botUsername;
    }

    public void setBotUsername(String botUsername) {
        this.botUsername = botUsername;
    }

    public List<String> getAllowedChannelNames() {
        return allowedChannelNames;
    }

    public void setAllowedChannelNames(List<String> allowedChannelNames) {
        this.allowedChannelNames = allowedChannelNames;
    }
}
