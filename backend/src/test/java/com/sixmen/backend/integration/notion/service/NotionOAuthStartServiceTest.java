package com.sixmen.backend.integration.notion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.client.NotionAuthorizationUrlFactory;
import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import com.sixmen.backend.integration.notion.domain.NotionOAuthAttempt;
import com.sixmen.backend.integration.notion.domain.NotionOAuthAttemptFactory;
import com.sixmen.backend.integration.notion.security.AesGcmNotionOAuthAttemptCookieCodec;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieRepository;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/** OAuth 시작 흐름의 생성, URL 구성, 쿠키 저장과 결과 반환 순서를 검증한다. */
class NotionOAuthStartServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-22T00:00:00Z");
    private static final Duration ATTEMPT_TTL = Duration.ofMinutes(5);
    private static final String GENERATED_STATE = "generated-state";
    private static final String RETURN_PATH = "/notion/complete";
    private static final String KEY_BASE64 = Base64.getEncoder().encodeToString(new byte[32]);

    /** 허용 경로 요청은 생성된 state의 승인 URL, 암호화 쿠키와 만료 시각을 함께 만들어야 한다. */
    @Test
    void startsOAuthForAllowedReturnPath() {
        AesGcmNotionOAuthAttemptCookieCodec codec = new AesGcmNotionOAuthAttemptCookieCodec(KEY_BASE64);
        NotionOAuthStartService service = service(codec);
        MockHttpServletResponse response = new MockHttpServletResponse();

        NotionOAuthStartResult result = service.start(42L, 10L, RETURN_PATH, response);

        assertThat(result.authorizationUrl().toString()).contains("state=" + GENERATED_STATE);
        assertThat(result.expiresAt()).isEqualTo(NOW.plus(ATTEMPT_TTL));
        String cookieValue = cookieValue(response.getHeader("Set-Cookie"));
        NotionOAuthAttempt savedAttempt = codec.decode(cookieValue);
        assertThat(savedAttempt.state()).isEqualTo(GENERATED_STATE);
        assertThat(savedAttempt.userId()).isEqualTo(42L);
        assertThat(savedAttempt.workspaceId()).isEqualTo(10L);
        assertThat(savedAttempt.returnPath()).isEqualTo(RETURN_PATH);
    }

    /** 유효하지 않은 사용자 ID는 Attempt 생성 단계에서 실패해 쿠키를 발급하지 않아야 한다. */
    @Test
    void doesNotIssueCookieForInvalidServiceUserId() {
        NotionOAuthStartService service = service(new AesGcmNotionOAuthAttemptCookieCodec(KEY_BASE64));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> service.start(0L, 10L, RETURN_PATH, response))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(response.getHeader("Set-Cookie")).isNull();
    }

    /** 허용 목록과 정확히 일치하지 않는 returnPath는 Attempt 생성 전에 거부하고 쿠키를 발급하지 않는다. */
    @Test
    void doesNotIssueCookieForDisallowedReturnPath() {
        NotionOAuthStartService service = service(new AesGcmNotionOAuthAttemptCookieCodec(KEY_BASE64));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> service.start(42L, 10L, "/notion/complete/", response))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(response.getHeader("Set-Cookie")).isNull();
    }

    /** 실제 하위 구성요소와 고정된 시간·state를 사용하는 Service를 만든다. */
    private NotionOAuthStartService service(AesGcmNotionOAuthAttemptCookieCodec codec) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        NotionOAuthProperties properties = properties();
        return new NotionOAuthStartService(
                new NotionOAuthAttemptFactory(
                        clock,
                        () -> GENERATED_STATE,
                        ATTEMPT_TTL,
                        properties.allowedReturnPaths()
                ),
                new NotionAuthorizationUrlFactory(properties),
                new NotionOAuthAttemptCookieRepository(
                        codec,
                        clock,
                        properties.cookieSecure(),
                        properties.redirectUri().getPath()
                )
        );
    }

    /** 테스트에 필요한 유효한 OAuth 설정을 반환한다. */
    private NotionOAuthProperties properties() {
        return new NotionOAuthProperties(
                "test-client-id",
                "test-client-secret",
                URI.create("http://localhost:8080/api/notion/oauth/callback"),
                URI.create("https://api.notion.com/v1/oauth/authorize"),
                URI.create("https://api.notion.com/v1/oauth/token"),
                URI.create("https://api.notion.com/v1/oauth/revoke"),
                "2026-03-11",
                KEY_BASE64,
                ATTEMPT_TTL,
                URI.create("http://localhost:3000"),
                true,
                Set.of(RETURN_PATH)
        );
    }

    /** Set-Cookie 헤더에서 암호화된 value만 추출한다. */
    private String cookieValue(String setCookie) {
        int valueStart = setCookie.indexOf('=') + 1;
        int valueEnd = setCookie.indexOf(';', valueStart);
        return setCookie.substring(valueStart, valueEnd);
    }
}
