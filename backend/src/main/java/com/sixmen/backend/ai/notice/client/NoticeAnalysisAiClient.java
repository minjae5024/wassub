package com.sixmen.backend.ai.notice.client;

import com.sixmen.backend.ai.notice.client.dto.NoticeAnalysisDispatchRequest;
import com.sixmen.backend.ai.notice.config.NoticeAiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * ai 서버(Python/FastAPI)에 공지 분석을 위탁하는 호출.
 *
 * <p>실패(타임아웃/커넥션 에러/비2xx)해도 예외를 올리지 않고 {@code false}만 반환한다 — 재시도는
 * 하지 않으며, 호출부가 {@code DISPATCH_FAILED} 전이 여부를 판단한다
 * (mattermost-webhook-confirmed-decisions.md §3-6).
 */
@Slf4j
@Component
public class NoticeAnalysisAiClient {

    private final RestClient noticeAiRestClient;
    private final NoticeAiProperties properties;

    public NoticeAnalysisAiClient(RestClient noticeAiRestClient, NoticeAiProperties properties) {
        this.noticeAiRestClient = noticeAiRestClient;
        this.properties = properties;
    }

    public boolean dispatch(Long noticeId, String rawText, String channelName) {
        try {
            noticeAiRestClient.post()
                    .uri("/api/v1/notices/analyze")
                    .header("X-Internal-Api-Key", properties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new NoticeAnalysisDispatchRequest(noticeId, rawText, channelName))
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception e) {
            log.error("ai 서버 공지 분석 호출에 실패했습니다: noticeId={}", noticeId, e);
            return false;
        }
    }
}
