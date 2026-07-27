package com.sixmen.backend.integration.notion.client;

import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.net.URI;
import java.util.Objects;
import org.springframework.web.util.UriComponentsBuilder;

/** Notion Public OAuth 승인 화면으로 이동할 URL을 설정값과 state로 생성한다. */
public final class NotionAuthorizationUrlFactory {

    private final NotionOAuthProperties properties;

    /** 승인 endpoint, client ID와 redirect URI를 가진 검증된 설정을 주입받는다. */
    public NotionAuthorizationUrlFactory(NotionOAuthProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    /**
     * 전달받은 state를 포함한 Notion Public OAuth 승인 URL을 생성한다.
     *
     * 처리 흐름:
     * 1. callback 검증에 사용할 state가 비어 있지 않은지 확인한다.
     * 2. 설정의 authorization URI를 기준으로 필수 쿼리 파라미터를 추가한다.
     * 3. 전체 쿼리 값을 UTF-8 URL 인코딩한 URI를 반환한다.
     *
     * 보안 주의:
     * client secret은 브라우저에 노출되는 승인 URL의 파라미터로 사용하지 않는다.
     */
    public URI create(String state) {
        if (state == null || state.isBlank()) {
            throw new IllegalArgumentException("state는 비어 있을 수 없습니다.");
        }
        return UriComponentsBuilder.fromUri(properties.authorizationUri())
                .queryParam("client_id", properties.clientId())
                .queryParam("redirect_uri", properties.redirectUri())
                .queryParam("response_type", "code")
                .queryParam("owner", "user")
                .queryParam("state", state)
                .build()
                .encode()
                .toUri();
    }
}
