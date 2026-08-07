package com.sixmen.backend.integration.mattermost.team.repository;

import com.sixmen.backend.integration.mattermost.team.domain.MattermostTeamChannel;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MattermostTeamChannelRepository extends JpaRepository<MattermostTeamChannel, Long> {

    boolean existsByTeamId(String teamId);

    Optional<MattermostTeamChannel> findByOutgoingWebhookTokenHash(String outgoingWebhookTokenHash);

    Optional<MattermostTeamChannel> findBySlashCommandTokenHash(String slashCommandTokenHash);

    Optional<MattermostTeamChannel> findByClassNumberIsNull();
}
