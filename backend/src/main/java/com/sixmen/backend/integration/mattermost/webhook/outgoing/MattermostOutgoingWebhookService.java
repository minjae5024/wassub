package com.sixmen.backend.integration.mattermost.webhook.outgoing;

import com.sixmen.backend.ai.notice.service.NoticeAnalysisService;
import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.stereotype.Service;

@Service
public class MattermostOutgoingWebhookService {

    private final MattermostProperties mattermostProperties;
    private final NoticeAnalysisService noticeAnalysisService;

    public MattermostOutgoingWebhookService(
            MattermostProperties mattermostProperties, NoticeAnalysisService noticeAnalysisService) {
        this.mattermostProperties = mattermostProperties;
        this.noticeAnalysisService = noticeAnalysisService;
    }

    public boolean isValidToken(String token) {
        byte[] actual = (token == null ? "" : token).getBytes(StandardCharsets.UTF_8);
        return mattermostProperties.getOutgoingWebhookTokens().stream()
                .anyMatch(expected -> MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual));
    }

    public void handleTrigger(MattermostOutgoingWebhookRequest request) {
        noticeAnalysisService.receiveNotice(request.channelId(), request.channelName(), request.text());
    }
}
