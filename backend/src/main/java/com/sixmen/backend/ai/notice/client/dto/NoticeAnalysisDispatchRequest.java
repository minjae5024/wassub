package com.sixmen.backend.ai.notice.client.dto;

/** {@code POST /api/v1/notices/analyze} 요청 바디. ai 서버가 pydantic alias(camelCase)로 그대로 받는다. */
public record NoticeAnalysisDispatchRequest(
        Long noticeId,
        String rawText,
        String channelName
) {
}
