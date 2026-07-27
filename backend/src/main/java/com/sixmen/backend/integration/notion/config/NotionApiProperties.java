package com.sixmen.backend.integration.notion.config;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Notion resource API 호출 대상의 HTTPS base URI를 보관한다. */
@ConfigurationProperties(prefix = "integration.notion.api")
public record NotionApiProperties(URI baseUri) {

    /** 외부 API 요청이 의도한 암호화된 provider endpoint로만 향하도록 base URI를 검증한다. */
    public NotionApiProperties {
        if (!isAbsoluteHttpsUri(baseUri)) {
            throw new IllegalArgumentException("baseUri 설정은 절대 HTTPS URI여야 합니다.");
        }
    }

    /** scheme뿐 아니라 실제 host가 있는 HTTPS 네트워크 URI인지 판별한다. */
    private static boolean isAbsoluteHttpsUri(URI uri) {
        return uri != null
                && uri.isAbsolute()
                && uri.getHost() != null
                && "https".equalsIgnoreCase(uri.getScheme());
    }
}
