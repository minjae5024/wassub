package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/** Notion Public OAuth 승인 URL의 필수 파라미터와 보안 규칙을 검증한다. */
class NotionAuthorizationUrlFactoryTest {

    private static final String CLIENT_SECRET = "client-secret-must-not-appear";

    /** 설정값과 전달받은 state를 Notion이 요구하는 승인 URL 파라미터로 구성해야 한다. */
    @Test
    void createsAuthorizationUrlWithRequiredParameters() {
        NotionAuthorizationUrlFactory factory = new NotionAuthorizationUrlFactory(properties());

        URI authorizationUrl = factory.create("generated-state");
        MultiValueMap<String, String> query = queryParameters(authorizationUrl);

        assertThat(authorizationUrl.getScheme()).isEqualTo("https");
        assertThat(authorizationUrl.getHost()).isEqualTo("api.notion.com");
        assertThat(authorizationUrl.getPath()).isEqualTo("/v1/oauth/authorize");
        assertThat(decoded(query, "client_id")).isEqualTo("test-client-id");
        assertThat(decoded(query, "redirect_uri"))
                .isEqualTo("http://localhost:8080/api/notion/oauth/callback");
        assertThat(decoded(query, "response_type")).isEqualTo("code");
        assertThat(decoded(query, "owner")).isEqualTo("user");
        assertThat(decoded(query, "state")).isEqualTo("generated-state");
    }

    /** state의 URL 예약 문자는 다른 쿼리 파라미터를 만들지 않도록 안전하게 인코딩해야 한다. */
    @Test
    void safelyEncodesStateAsSingleQueryParameter() {
        NotionAuthorizationUrlFactory factory = new NotionAuthorizationUrlFactory(properties());
        String state = "state with +/?&= characters";

        URI authorizationUrl = factory.create(state);
        MultiValueMap<String, String> query = queryParameters(authorizationUrl);

        assertThat(decoded(query, "state")).isEqualTo(state);
        assertThat(query).containsOnlyKeys("client_id", "redirect_uri", "response_type", "owner", "state");
    }

    /** null, 빈 문자열과 공백 state는 callback 검증에 사용할 수 없으므로 거부한다. */
    @Test
    void rejectsBlankState() {
        NotionAuthorizationUrlFactory factory = new NotionAuthorizationUrlFactory(properties());

        assertThatThrownBy(() -> factory.create(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> factory.create("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> factory.create("   ")).isInstanceOf(IllegalArgumentException.class);
    }

    /** Public OAuth 승인 URL에는 서버만 알아야 하는 client secret이 포함되지 않아야 한다. */
    @Test
    void neverIncludesClientSecret() {
        NotionAuthorizationUrlFactory factory = new NotionAuthorizationUrlFactory(properties());

        assertThat(factory.create("generated-state").toString()).doesNotContain(CLIENT_SECRET);
    }

    /** 승인 URL 생성에 필요한 전체 설정 fixture를 반환한다. */
    private NotionOAuthProperties properties() {
        return new NotionOAuthProperties(
                "test-client-id",
                CLIENT_SECRET,
                URI.create("http://localhost:8080/api/notion/oauth/callback"),
                URI.create("https://api.notion.com/v1/oauth/authorize"),
                URI.create("https://api.notion.com/v1/oauth/token"),
                URI.create("https://api.notion.com/v1/oauth/revoke"),
                "2026-03-11",
                "cookie-encryption-key",
                Duration.ofMinutes(5),
                URI.create("http://localhost:3000"),
                true,
                Set.of("/notion/complete")
        );
    }

    /** 생성된 URI에서 인코딩된 쿼리 파라미터를 구조적으로 읽는다. */
    private MultiValueMap<String, String> queryParameters(URI uri) {
        return UriComponentsBuilder.fromUri(uri).build(true).getQueryParams();
    }

    /** 테스트 비교를 위해 URL-safe하게 인코딩된 쿼리 값을 UTF-8로 복원한다. */
    private String decoded(MultiValueMap<String, String> query, String name) {
        return UriUtils.decode(query.getFirst(name), StandardCharsets.UTF_8);
    }
}
