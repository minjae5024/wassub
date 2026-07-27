package com.sixmen.backend.integration.notion.config;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Notion 외부 HTTP 요청이 DB 잠금을 무기한 유지하지 않도록 timeout 범위를 검증한다. */
class NotionHttpClientPropertiesTest {

    /** 0 이하 또는 30초 초과 timeout은 시작 시점에 거부해야 한다. */
    @Test
    void rejectsInvalidTimeoutRange() {
        assertThatThrownBy(() -> new NotionHttpClientProperties(Duration.ZERO, Duration.ofSeconds(5)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionHttpClientProperties(Duration.ofSeconds(3), Duration.ofSeconds(31)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
