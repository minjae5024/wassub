package com.sixmen.backend.integration.mattermost.webhook.outgoing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.notice.service.NoticeAnalysisService;
import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookRequest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MattermostOutgoingWebhookServiceTest {

    @Mock
    private MattermostProperties mattermostProperties;

    @Mock
    private NoticeAnalysisService noticeAnalysisService;

    @Test
    void isValidToken_returnsTrue_whenTokenMatchesConfiguredValue() {
        when(mattermostProperties.getOutgoingWebhookTokens()).thenReturn(List.of("configured-token"));
        MattermostOutgoingWebhookService service =
                new MattermostOutgoingWebhookService(mattermostProperties, noticeAnalysisService);

        assertThat(service.isValidToken("configured-token")).isTrue();
    }

    @Test
    void isValidToken_returnsTrue_whenTokenMatchesAnyConfiguredValue() {
        when(mattermostProperties.getOutgoingWebhookTokens())
                .thenReturn(List.of("configured-token", "second-configured-token"));
        MattermostOutgoingWebhookService service =
                new MattermostOutgoingWebhookService(mattermostProperties, noticeAnalysisService);

        assertThat(service.isValidToken("second-configured-token")).isTrue();
    }

    @Test
    void isValidToken_returnsFalse_whenTokenDoesNotMatch() {
        when(mattermostProperties.getOutgoingWebhookTokens()).thenReturn(List.of("configured-token"));
        MattermostOutgoingWebhookService service =
                new MattermostOutgoingWebhookService(mattermostProperties, noticeAnalysisService);

        assertThat(service.isValidToken("wrong-token")).isFalse();
    }

    @Test
    void isValidToken_returnsFalse_whenTokenIsNull() {
        when(mattermostProperties.getOutgoingWebhookTokens()).thenReturn(List.of("configured-token"));
        MattermostOutgoingWebhookService service =
                new MattermostOutgoingWebhookService(mattermostProperties, noticeAnalysisService);

        assertThat(service.isValidToken(null)).isFalse();
    }

    @Test
    void handleTrigger_delegatesToNoticeAnalysisService_withChannelIdAndText() {
        MattermostOutgoingWebhookService service =
                new MattermostOutgoingWebhookService(mattermostProperties, noticeAnalysisService);

        service.handleTrigger(new MattermostOutgoingWebhookRequest(
                "token", "team-id", "team-domain", "channel-id", "channel-name",
                "123456", "post-id", "user-id", "user-name", "hello", "trigger"
        ));

        verify(noticeAnalysisService).receiveNotice("channel-id", "channel-name", "hello");
    }
}
