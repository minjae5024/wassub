package com.sixmen.backend.integration.mattermost.team.service;

import com.sixmen.backend.integration.mattermost.security.MattermostTokenHasher;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.integration.mattermost.team.domain.MattermostTeamChannel;
import com.sixmen.backend.integration.mattermost.team.repository.MattermostTeamChannelRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@code mattermost_team_channels} 조회 전용 서비스. 트래픽 규모상 캐싱은 도입하지 않는다(매 요청 DB 조회). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MattermostTeamChannelService {

    private final MattermostTeamChannelRepository repository;
    private final MattermostTokenHasher hasher;
    private final OAuthTokenCipher cipher;

    public boolean isValidOutgoingToken(String token) {
        return resolveByOutgoingToken(token).isPresent();
    }

    public Optional<MattermostTeamChannel> resolveByOutgoingToken(String token) {
        if (token == null) {
            return Optional.empty();
        }
        return repository.findByOutgoingWebhookTokenHash(hasher.sha256Hex(token));
    }

    public boolean isValidSlashCommandToken(String token) {
        if (token == null) {
            return false;
        }
        return repository.findBySlashCommandTokenHash(hasher.sha256Hex(token)).isPresent();
    }

    /**
     * 전체공지 채널(class_number IS NULL)의 incoming webhook ID를 복호화해 반환한다.
     *
     * <p>Why: incoming webhook은 특정 팀에 종속되고 {@code channel} override는 그 팀 안에서만
     * 유효하다. 이 프로젝트가 단일 Mattermost 팀만 다루므로 전역 webhook 하나로 모든 채널에
     * 보낼 수 있다(flows/gitlab-mr-mattermost-notification.md §1).
     */
    public Optional<String> decryptedGlobalIncomingWebhookId() {
        return repository.findByClassNumberIsNull()
                .map(MattermostTeamChannel::getIncomingWebhookIdEncrypted)
                .filter(encrypted -> encrypted != null && !encrypted.isBlank())
                .map(cipher::decrypt);
    }
}
