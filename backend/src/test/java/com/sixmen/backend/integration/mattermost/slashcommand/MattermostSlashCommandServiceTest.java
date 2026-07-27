package com.sixmen.backend.integration.mattermost.slashcommand;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.slashcommand.dto.MattermostSlashCommandRequest;
import com.sixmen.backend.integration.mattermost.slashcommand.dto.MattermostSlashCommandResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MattermostSlashCommandServiceTest {

    @Mock
    private MattermostProperties mattermostProperties;

    @Test
    void isValidToken_returnsTrue_whenTokenMatchesConfiguredValue() {
        when(mattermostProperties.getSlashCommandToken()).thenReturn("configured-token");
        MattermostSlashCommandService service = new MattermostSlashCommandService(mattermostProperties);

        assertThat(service.isValidToken("configured-token")).isTrue();
    }

    @Test
    void isValidToken_returnsFalse_whenTokenDoesNotMatch() {
        when(mattermostProperties.getSlashCommandToken()).thenReturn("configured-token");
        MattermostSlashCommandService service = new MattermostSlashCommandService(mattermostProperties);

        assertThat(service.isValidToken("wrong-token")).isFalse();
    }

    @Test
    void isValidToken_returnsFalse_whenTokenIsNull() {
        when(mattermostProperties.getSlashCommandToken()).thenReturn("configured-token");
        MattermostSlashCommandService service = new MattermostSlashCommandService(mattermostProperties);

        assertThat(service.isValidToken(null)).isFalse();
    }

    @Test
    void handleCommand_returnsRequestTextAsIs() {
        MattermostSlashCommandService service = new MattermostSlashCommandService(mattermostProperties);

        MattermostSlashCommandResponse response = service.handleCommand(new MattermostSlashCommandRequest(
                "token", "team-id", "team-domain", "channel-id", "channel-name",
                "user-1", "hjw", "/wassub", "안녕하세요"
        ));

        assertThat(response.responseType()).isEqualTo("ephemeral");
        assertThat(response.text()).isEqualTo("안녕하세요");
    }

    @Test
    void handleCommand_returnsNoMessageText_whenTextIsBlank() {
        MattermostSlashCommandService service = new MattermostSlashCommandService(mattermostProperties);

        MattermostSlashCommandResponse response = service.handleCommand(new MattermostSlashCommandRequest(
                "token", "team-id", "team-domain", "channel-id", "channel-name",
                "user-1", "hjw", "/wassub", null
        ));

        assertThat(response.responseType()).isEqualTo("ephemeral");
        assertThat(response.text()).isEqualTo("전송할 메시지가 없습니다.");
    }
}
