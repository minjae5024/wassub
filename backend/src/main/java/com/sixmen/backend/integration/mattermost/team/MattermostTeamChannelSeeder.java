package com.sixmen.backend.integration.mattermost.team;

import com.sixmen.backend.integration.mattermost.security.MattermostTokenHasher;
import com.sixmen.backend.integration.mattermost.team.config.MattermostChannelSeedProperties;
import com.sixmen.backend.integration.mattermost.team.config.MattermostChannelSeedProperties.Channel;
import com.sixmen.backend.integration.mattermost.team.domain.MattermostTeamChannel;
import com.sixmen.backend.integration.mattermost.team.repository.MattermostTeamChannelRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 기동 시 {@code mattermost_team_channels} 8행을 채운다. 토큰 원문은 seed 시점에만 쓰이고
 * DB에는 해시/암호문만 저장된다.
 *
 * <p>이미 존재하는 행(teamId 기준)은 건드리지 않아 멱등하다. team-id/outgoing 토큰이 비어있는
 * 엔트리는 조용히 건너뛴다 — 로컬 개발에서는 8개 채널 중 일부(예: 전체공지 하나)만 설정해도
 * 기동할 수 있어야 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MattermostTeamChannelSeeder implements ApplicationRunner {

    private final MattermostChannelSeedProperties seedProperties;
    private final MattermostTeamChannelRepository repository;
    private final MattermostTokenHasher hasher;
    private final OAuthTokenCipher cipher;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (Channel channel : seedProperties.getChannels()) {
            seedOne(channel);
        }
    }

    private void seedOne(Channel channel) {
        if (isBlank(channel.getTeamId()) || isBlank(channel.getOutgoingWebhookToken())) {
            return;
        }
        if (repository.existsByTeamId(channel.getTeamId())) {
            return;
        }

        String incomingWebhookIdEncrypted = isBlank(channel.getIncomingWebhookId())
                ? null
                : cipher.encrypt(channel.getIncomingWebhookId());
        String slashCommandTokenHash = isBlank(channel.getSlashCommandToken())
                ? null
                : hasher.sha256Hex(channel.getSlashCommandToken());

        repository.save(MattermostTeamChannel.create(
                channel.getChannelName(),
                channel.getClassNumber(),
                channel.getTeamId(),
                hasher.sha256Hex(channel.getOutgoingWebhookToken()),
                incomingWebhookIdEncrypted,
                slashCommandTokenHash
        ));
        log.info("Seeded mattermost_team_channels row: classNumber={}, channelName={}",
                channel.getClassNumber(), channel.getChannelName());
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
