package com.sixmen.backend.integration.mattermost.webhook.outgoing;

import com.sixmen.backend.ai.dto.AiNoticeAnalysisResponse;
import com.sixmen.backend.ai.service.AiNoticeAnalysisService;
import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookRequest;
import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class MattermostOutgoingWebhookService {

    private static final String NO_MESSAGE_TEXT = "전달할 메시지가 없습니다.";
    private static final int MIN_TEXT_LENGTH = 5;
    private static final DateTimeFormatter DEADLINE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final MattermostProperties mattermostProperties;
    private final AiNoticeAnalysisService aiNoticeAnalysisService;

    public MattermostOutgoingWebhookService(
            MattermostProperties mattermostProperties,
            AiNoticeAnalysisService aiNoticeAnalysisService
    ) {
        this.mattermostProperties = mattermostProperties;
        this.aiNoticeAnalysisService = aiNoticeAnalysisService;
    }

    public boolean isValidToken(String token) {
        byte[] expected = mattermostProperties.getOutgoingWebhookToken().getBytes(StandardCharsets.UTF_8);
        byte[] actual = (token == null ? "" : token).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    public MattermostOutgoingWebhookResponse handleTrigger(MattermostOutgoingWebhookRequest request) {
        log.info("Mattermost outgoing webhook triggered: triggerWord={}, channelId={}, userName={}",
                request.triggerWord(), request.channelId(), request.userName());

        if (isBotMessage(request.userName()) || !isAllowedChannel(request.channelName())) {
            return new MattermostOutgoingWebhookResponse(null);
        }

        String text = stripTriggerWord(request.text(), request.triggerWord());
        if (text.length() < MIN_TEXT_LENGTH) {
            return new MattermostOutgoingWebhookResponse(NO_MESSAGE_TEXT);
        }

        AiNoticeAnalysisResponse result = aiNoticeAnalysisService.analyze(text);
        return new MattermostOutgoingWebhookResponse(formatSummary(result));
    }

    private boolean isBotMessage(String userName) {
        String botUsername = mattermostProperties.getBotUsername();
        return botUsername != null && botUsername.equals(userName);
    }

    private boolean isAllowedChannel(String channelName) {
        List<String> allowedChannelNames = mattermostProperties.getAllowedChannelNames();
        return allowedChannelNames != null && allowedChannelNames.contains(channelName);
    }

    private String stripTriggerWord(String text, String triggerWord) {
        if (text == null) {
            return "";
        }
        String stripped = text;
        if (triggerWord != null && !triggerWord.isBlank()) {
            stripped = stripped.replaceFirst("^\\s*" + Pattern.quote(triggerWord), "");
        }
        return stripped.strip().replaceAll("\\s+", " ");
    }

    private String formatSummary(AiNoticeAnalysisResponse result) {
        String importance = result.important() ? "높음" : "낮음";
        String deadline = result.deadline() != null ? result.deadline().format(DEADLINE_FORMATTER) : "없음";
        return "✅ 공지 저장됨 (중요도: %s, 마감: %s) — %s".formatted(importance, deadline, result.summary());
    }
}
