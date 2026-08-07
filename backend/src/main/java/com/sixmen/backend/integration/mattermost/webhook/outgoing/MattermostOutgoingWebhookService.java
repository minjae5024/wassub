package com.sixmen.backend.integration.mattermost.webhook.outgoing;

import com.sixmen.backend.ai.notice.service.NoticeAnalysisService;
import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.team.domain.MattermostTeamChannel;
import com.sixmen.backend.integration.mattermost.team.service.MattermostTeamChannelService;
import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookRequest;
import org.springframework.stereotype.Service;

@Service
public class MattermostOutgoingWebhookService {

    private final MattermostTeamChannelService teamChannelService;
    private final NoticeAnalysisService noticeAnalysisService;
    private final MattermostProperties properties;

    public MattermostOutgoingWebhookService(
            MattermostTeamChannelService teamChannelService, NoticeAnalysisService noticeAnalysisService,
            MattermostProperties properties) {
        this.teamChannelService = teamChannelService;
        this.noticeAnalysisService = noticeAnalysisService;
        this.properties = properties;
    }

    public boolean isValidToken(String token) {
        return teamChannelService.isValidOutgoingToken(token);
    }

    public void handleTrigger(MattermostOutgoingWebhookRequest request) {
        Integer classNumber = teamChannelService.resolveByOutgoingToken(request.token())
                .map(MattermostTeamChannel::getClassNumber)
                .orElse(null);
        String sourceUrl = buildSourceUrl(request.teamDomain(), request.postId());
        noticeAnalysisService.receiveNotice(
                request.channelId(), request.channelName(), request.text(), classNumber, sourceUrl);
    }

    // Why: 웹훅 payload의 teamDomain+postId가 이 공지 메시지 자신의 permalink를 조립하는 데
    // 충분하다(Mattermost 공식 outgoing webhook 스펙상 post_id=트리거한 메시지 자신의 ID) —
    // raw_text를 파싱해 게시물 ID를 추출할 필요가 없다. 둘 중 하나라도 없으면 링크를 만들 수
    // 없으므로 null(프론트는 링크 없이 표시).
    private String buildSourceUrl(String teamDomain, String postId) {
        if (teamDomain == null || teamDomain.isBlank() || postId == null || postId.isBlank()) {
            return null;
        }
        String baseUrl = properties.getBaseUrl();
        String trimmedBaseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return trimmedBaseUrl + "/" + teamDomain + "/pl/" + postId;
    }
}
