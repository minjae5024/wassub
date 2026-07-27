package com.sixmen.backend.integration.mattermost.webhook.outgoing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MattermostOutgoingWebhookServiceTest {

    @Mock
    private MattermostProperties mattermostProperties;

    @Test
    void isValidToken_returnsTrue_whenTokenMatchesConfiguredValue() {
        when(mattermostProperties.getOutgoingWebhookToken()).thenReturn("configured-token");
        MattermostOutgoingWebhookService service = new MattermostOutgoingWebhookService(mattermostProperties);

        assertThat(service.isValidToken("configured-token")).isTrue();
    }

    @Test
    void isValidToken_returnsFalse_whenTokenDoesNotMatch() {
        when(mattermostProperties.getOutgoingWebhookToken()).thenReturn("configured-token");
        MattermostOutgoingWebhookService service = new MattermostOutgoingWebhookService(mattermostProperties);

        assertThat(service.isValidToken("wrong-token")).isFalse();
    }

    @Test
    void isValidToken_returnsFalse_whenTokenIsNull() {
        when(mattermostProperties.getOutgoingWebhookToken()).thenReturn("configured-token");
        MattermostOutgoingWebhookService service = new MattermostOutgoingWebhookService(mattermostProperties);

        assertThat(service.isValidToken(null)).isFalse();
    }

    @Test
    void handleTrigger_doesNotThrow_onValidRequest() {
        MattermostOutgoingWebhookService service = new MattermostOutgoingWebhookService(mattermostProperties);

        service.handleTrigger(new MattermostOutgoingWebhookRequest(
                "token", "team-id", "team-domain", "channel-id", "channel-name",
                "123456", "post-id", "user-id", "user-name", "hello", "trigger"
        ));
    }
}
