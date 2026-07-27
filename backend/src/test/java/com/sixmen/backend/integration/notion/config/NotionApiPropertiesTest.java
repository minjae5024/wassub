package com.sixmen.backend.integration.notion.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import org.junit.jupiter.api.Test;

/** Notion API base URI의 보안 경계를 검증한다. */
class NotionApiPropertiesTest {

    /** HTTPS 절대 URI만 API base URI로 보존해야 한다. */
    @Test
    void acceptsAbsoluteHttpsBaseUri() {
        NotionApiProperties properties = new NotionApiProperties(URI.create("https://api.notion.com"));

        assertThat(properties.baseUri()).isEqualTo(URI.create("https://api.notion.com"));
    }

    /** 평문 HTTP URI는 provider 통신 보안 경계를 약화시키므로 거부해야 한다. */
    @Test
    void rejectsHttpBaseUri() {
        assertThatThrownBy(() -> new NotionApiProperties(URI.create("http://api.notion.com")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("baseUri");
    }

    /** host 없는 상대 URI는 의도하지 않은 요청 대상을 만들 수 있으므로 거부해야 한다. */
    @Test
    void rejectsRelativeBaseUri() {
        assertThatThrownBy(() -> new NotionApiProperties(URI.create("/v1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("baseUri");
    }
}
