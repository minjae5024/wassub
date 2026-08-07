package com.sixmen.backend.integration.notion.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Notion 외부 요청이 DB 잠금과 요청 thread를 무기한 점유하지 않도록 timeout을 제한한다. */
@ConfigurationProperties(prefix = "integration.notion.http")
public record NotionHttpClientProperties(Duration connectTimeout, Duration readTimeout) {

    private static final Duration MAX_TIMEOUT = Duration.ofSeconds(30);

    /** connect/read timeout을 0초 초과 30초 이하로 검증한다. */
    public NotionHttpClientProperties {
        requireValid(connectTimeout, "connectTimeout");
        requireValid(readTimeout, "readTimeout");
    }

    private static void requireValid(Duration timeout, String name) {
        if (timeout == null || timeout.isZero() || timeout.isNegative() || timeout.compareTo(MAX_TIMEOUT) > 0) {
            throw new IllegalArgumentException(name + " 설정은 0초 초과 30초 이하여야 합니다.");
        }
    }
}
