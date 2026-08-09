package com.sixmen.backend.integration.mattermost.webhook.outgoing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.notice.service.NoticeAnalysisService;
import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.team.domain.MattermostTeamChannel;
import com.sixmen.backend.integration.mattermost.team.service.MattermostTeamChannelService;
import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookRequest;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MattermostOutgoingWebhookServiceTest {

    @Mock
    private MattermostTeamChannelService teamChannelService;

    @Mock
    private NoticeAnalysisService noticeAnalysisService;

    @Mock
    private MattermostProperties properties;

    private MattermostOutgoingWebhookService service() {
        return new MattermostOutgoingWebhookService(teamChannelService, noticeAnalysisService, properties);
    }

    private static MattermostTeamChannel channel(Integer classNumber) {
        return MattermostTeamChannel.create("채널", classNumber, "team-id", "hash", null, null);
    }

    @Test
    void isValidToken_delegatesToTeamChannelService() {
        when(teamChannelService.isValidOutgoingToken("configured-token")).thenReturn(true);

        assertThat(service().isValidToken("configured-token")).isTrue();
    }

    @Test
    void handleTrigger_resolvesClassNumberAndSourceUrl_thenDelegatesToNoticeAnalysisService() {
        when(teamChannelService.resolveByOutgoingToken("token")).thenReturn(Optional.of(channel(5)));
        when(properties.getBaseUrl()).thenReturn("https://meeting.ssafy.com/");

        service().handleTrigger(new MattermostOutgoingWebhookRequest(
                "token", "team-id", "team-domain", "channel-id", "channel-name",
                "123456", "post-id", "user-id", "user-name", "hello", "trigger"
        ));

        verify(noticeAnalysisService).receiveNotice(
                "channel-id", "channel-name", "hello", 5, "https://meeting.ssafy.com/team-domain/pl/post-id");
    }

    @Test
    void handleTrigger_usesNullClassNumber_whenTokenDoesNotResolveToTeamChannel() {
        when(teamChannelService.resolveByOutgoingToken("token")).thenReturn(Optional.empty());
        when(properties.getBaseUrl()).thenReturn("https://meeting.ssafy.com/");

        service().handleTrigger(new MattermostOutgoingWebhookRequest(
                "token", "team-id", "team-domain", "channel-id", "channel-name",
                "123456", "post-id", "user-id", "user-name", "hello", "trigger"
        ));

        verify(noticeAnalysisService).receiveNotice(
                "channel-id", "channel-name", "hello", null, "https://meeting.ssafy.com/team-domain/pl/post-id");
    }
}
