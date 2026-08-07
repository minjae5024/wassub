package com.sixmen.backend.integration.mattermost.slashcommand;

import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.slashcommand.dto.MattermostSlashCommandRequest;
import com.sixmen.backend.integration.mattermost.slashcommand.dto.MattermostSlashCommandResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class MattermostSlashCommandService {

    private static final String RESPONSE_TYPE_EPHEMERAL = "ephemeral";
    private static final String NO_MESSAGE_TEXT = "전송할 메시지가 없습니다.";

    private final MattermostProperties mattermostProperties;

    public MattermostSlashCommandService(MattermostProperties mattermostProperties) {
        this.mattermostProperties = mattermostProperties;
    }

    public boolean isValidToken(String token) {
        byte[] expected = mattermostProperties.getSlashCommandToken().getBytes(StandardCharsets.UTF_8);
        byte[] actual = (token == null ? "" : token).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    public MattermostSlashCommandResponse handleCommand(MattermostSlashCommandRequest request) {
        log.info("Mattermost slash command handled: userId={}, userName={}, channelId={}",
                request.userId(), request.userName(), request.channelId());

        String text = (request.text() == null || request.text().isBlank())
                ? NO_MESSAGE_TEXT
                : request.text();
        return new MattermostSlashCommandResponse(RESPONSE_TYPE_EPHEMERAL, text);
    }
}
