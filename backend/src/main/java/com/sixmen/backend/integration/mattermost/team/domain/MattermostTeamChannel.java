package com.sixmen.backend.integration.mattermost.team.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 전체공지 채널 1개 + 1~7반 채널의 Mattermost 연동 설정. 8행 고정 시드이며 런타임에
 * 늘어나거나 줄어들지 않는다.
 */
@Entity
@Table(name = "mattermost_team_channels", uniqueConstraints = {
        @UniqueConstraint(name = "uk_mattermost_team_channel_class_number", columnNames = {"class_number"}),
        @UniqueConstraint(name = "uk_mattermost_team_channel_team_id", columnNames = {"team_id"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MattermostTeamChannel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "channel_name", nullable = false)
    private String channelName;

    // Why: null이면 전체공지 채널, 1~7이면 해당 반 채널.
    @Column(name = "class_number")
    private Integer classNumber;

    @Column(name = "team_id", nullable = false)
    private String teamId;

    @Column(name = "outgoing_webhook_token_hash", nullable = false)
    private String outgoingWebhookTokenHash;

    @Column(name = "incoming_webhook_id_encrypted", columnDefinition = "TEXT")
    private String incomingWebhookIdEncrypted;

    @Column(name = "slash_command_token_hash")
    private String slashCommandTokenHash;

    public static MattermostTeamChannel create(
            String channelName,
            Integer classNumber,
            String teamId,
            String outgoingWebhookTokenHash,
            String incomingWebhookIdEncrypted,
            String slashCommandTokenHash
    ) {
        MattermostTeamChannel channel = new MattermostTeamChannel();
        channel.channelName = channelName;
        channel.classNumber = classNumber;
        channel.teamId = teamId;
        channel.outgoingWebhookTokenHash = outgoingWebhookTokenHash;
        channel.incomingWebhookIdEncrypted = incomingWebhookIdEncrypted;
        channel.slashCommandTokenHash = slashCommandTokenHash;
        return channel;
    }
}
