package com.sixmen.backend.ai.review.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * FastAPI(ai 서버) AI 리뷰 연동 설정.
 *
 * <p>{@code outboundApiKey}는 <b>Spring→FastAPI</b> 방향 키({@code INTERNAL_API_KEY})다.
 * 반대 방향(FastAPI→Spring)은 {@code app.internal-api-key}({@code INTERNAL_AI_API_KEY})를 쓰며
 * {@code InternalApiKeyFilter}가 검증한다. 한쪽 키가 유출돼도 반대 방향은 뚫리지 않는다.
 */
@Component
@ConfigurationProperties(prefix = "app.integration.ai-review")
public class AiReviewProperties {

    private String baseUrl;
    private String outboundApiKey;

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getOutboundApiKey() {
        return outboundApiKey;
    }

    public void setOutboundApiKey(String outboundApiKey) {
        this.outboundApiKey = outboundApiKey;
    }
}
