package com.sixmen.backend.integration.mattermost.team.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 애플리케이션 기동 시 {@code mattermost_team_channels} 8행을 시드하기 위한 원문 값.
 * 값 자체는 시드가 끝나면 더 이상 쓰이지 않는다 — 런타임 조회는 항상 DB(해시/암호문)를 거친다.
 */
@Component
@ConfigurationProperties(prefix = "app.integration.mattermost.seed")
public class MattermostChannelSeedProperties {

    private List<Channel> channels = new ArrayList<>();

    public List<Channel> getChannels() {
        return channels;
    }

    public void setChannels(List<Channel> channels) {
        this.channels = channels;
    }

    public static class Channel {
        private Integer classNumber;
        private String channelName;
        private String teamId;
        private String outgoingWebhookToken;
        private String incomingWebhookId;
        private String slashCommandToken;

        public Integer getClassNumber() {
            return classNumber;
        }

        public void setClassNumber(Integer classNumber) {
            this.classNumber = classNumber;
        }

        public String getChannelName() {
            return channelName;
        }

        public void setChannelName(String channelName) {
            this.channelName = channelName;
        }

        public String getTeamId() {
            return teamId;
        }

        public void setTeamId(String teamId) {
            this.teamId = teamId;
        }

        public String getOutgoingWebhookToken() {
            return outgoingWebhookToken;
        }

        public void setOutgoingWebhookToken(String outgoingWebhookToken) {
            this.outgoingWebhookToken = outgoingWebhookToken;
        }

        public String getIncomingWebhookId() {
            return incomingWebhookId;
        }

        public void setIncomingWebhookId(String incomingWebhookId) {
            this.incomingWebhookId = incomingWebhookId;
        }

        public String getSlashCommandToken() {
            return slashCommandToken;
        }

        public void setSlashCommandToken(String slashCommandToken) {
            this.slashCommandToken = slashCommandToken;
        }
    }
}
