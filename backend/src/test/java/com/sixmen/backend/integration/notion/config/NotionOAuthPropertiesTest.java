package com.sixmen.backend.integration.notion.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Notion OAuth 외부 설정의 바인딩과 시작 시 검증 규칙을 확인한다.
 *
 * 테스트 경계:
 * 실제 OAuth 요청은 실행하지 않고 Spring 설정 바인딩과 Bean 생성 성공 여부만 다룬다.
 */
class NotionOAuthPropertiesTest {

    private static final String PREFIX = "integration.notion.oauth.";
    private static final String CLIENT_SECRET = "test-client-secret-do-not-expose";
    private static final String COOKIE_SECRET = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static final String TOKEN_ENCRYPTION_KEY = "AQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(NotionOAuthConfiguration.class)
            .withPropertyValues(validProperties());

    /**
     * 검증 상황:
     * 모든 필수 환경 설정이 유효할 때 Spring이 설정 객체로 정확히 변환해야 한다.
     *
     * 기대 결과:
     * URI, Duration과 return path 목록을 원래 타입으로 조회할 수 있다.
     */
    @Test
    void bindsValidConfiguration() {
        contextRunner.run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            NotionOAuthProperties properties = context.getBean(NotionOAuthProperties.class);

            assertThat(properties.clientId()).isEqualTo("test-client-id");
            assertThat(properties.redirectUri()).isEqualTo(URI.create("http://localhost:8080/api/notion/oauth/callback"));
            assertThat(properties.authorizationUri()).isEqualTo(URI.create("https://api.notion.com/v1/oauth/authorize"));
            assertThat(properties.tokenUri()).isEqualTo(URI.create("https://api.notion.com/v1/oauth/token"));
            assertThat(properties.revokeUri()).isEqualTo(URI.create("https://api.notion.com/v1/oauth/revoke"));
            assertThat(properties.attemptTtl()).isEqualTo(Duration.ofMinutes(5));
            assertThat(properties.cookieSecure()).isFalse();
            assertThat(properties.allowedReturnPaths())
                    .containsExactlyInAnyOrder("/notion/complete", "/settings/integrations");
        });
    }

    /**
     * 검증 상황:
     * client ID가 빈 문자열이면 외부 연동 대상을 식별할 수 없다.
     *
     * 기대 결과:
     * 애플리케이션 컨텍스트 시작 단계에서 설정 검증이 실패한다.
     */
    @Test
    void rejectsBlankClientId() {
        contextRunner
                .withPropertyValues(PREFIX + "client-id=")
                .run(context -> assertThat(context.getStartupFailure()).isNotNull());
    }

    /** revokeUri는 절대 HTTPS provider endpoint여야 하므로 안전하지 않거나 잘못된 대상은 시작 시 거부한다. */
    @Test
    void rejectsNonHttpsRevokeUri() {
        contextRunner
                .withPropertyValues(PREFIX + "revoke-uri=http://api.notion.com/v1/oauth/revoke")
                .run(context -> assertThat(context.getStartupFailure()).isNotNull());
    }

    /**
     * 검증 상황:
     * OAuth 시도 정보가 허용된 최대 수명인 5분을 초과한다.
     *
     * 기대 결과:
     * 오래된 state의 재사용 가능성을 줄이기 위해 컨텍스트 시작이 실패한다.
     */
    @Test
    void rejectsAttemptTtlLongerThanFiveMinutes() {
        contextRunner
                .withPropertyValues(PREFIX + "attempt-ttl=301s")
                .run(context -> assertThat(context.getStartupFailure()).isNotNull());
    }

    /**
     * 검증 상황:
     * OAuth 완료 후 복귀 경로로 외부 HTTPS 주소가 입력된다.
     *
     * 기대 결과:
     * 오픈 리다이렉트를 막기 위해 내부 경로가 아닌 설정은 시작 시 거부한다.
     */
    @Test
    void rejectsExternalReturnPath() {
        contextRunner
                .withPropertyValues(PREFIX + "allowed-return-paths[0]=https://evil.example/callback")
                .run(context -> assertThat(context.getStartupFailure()).isNotNull());
    }

    /**
     * 검증 상황:
     * 설정 객체가 로그나 디버거에서 문자열로 변환된다.
     *
     * 기대 결과:
     * client secret과 쿠키 암호화 키 원문은 문자열에 포함되지 않는다.
     */
    @Test
    void masksSecretsInToString() {
        NotionOAuthProperties properties = new NotionOAuthProperties(
                "test-client-id",
                CLIENT_SECRET,
                URI.create("http://localhost:8080/api/notion/oauth/callback"),
                URI.create("https://api.notion.com/v1/oauth/authorize"),
                URI.create("https://api.notion.com/v1/oauth/token"),
                URI.create("https://api.notion.com/v1/oauth/revoke"),
                "2026-03-11",
                COOKIE_SECRET,
                Duration.ofMinutes(5),
                URI.create("http://localhost:3000"),
                false,
                Set.of("/notion/complete")
        );

        assertThat(properties.toString())
                .doesNotContain(CLIENT_SECRET)
                .doesNotContain(COOKIE_SECRET)
                .contains("***");
    }

    /**
     * 검증 상황:
     * 다른 공개 설정이 잘못되어 컨텍스트 시작 예외가 만들어진다.
     *
     * 기대 결과:
     * 예외 메시지와 전체 stack trace 어디에도 함께 바인딩된 Secret 원문이 나타나지 않는다.
     */
    @Test
    void doesNotExposeSecretsInConfigurationFailure() {
        contextRunner
                .withPropertyValues(PREFIX + "redirect-uri=relative/callback")
                .run(context -> {
                    Throwable failure = context.getStartupFailure();
                    assertThat(failure).isNotNull();
                    assertThat(stackTraceOf(failure))
                            .doesNotContain(CLIENT_SECRET)
                            .doesNotContain(COOKIE_SECRET);
                });
    }

    /** 정상 바인딩에 필요한 최소 외부 설정을 반환한다. */
    private String[] validProperties() {
        return new String[] {
                PREFIX + "client-id=test-client-id",
                PREFIX + "client-secret=" + CLIENT_SECRET,
                PREFIX + "redirect-uri=http://localhost:8080/api/notion/oauth/callback",
                PREFIX + "authorization-uri=https://api.notion.com/v1/oauth/authorize",
                PREFIX + "token-uri=https://api.notion.com/v1/oauth/token",
                PREFIX + "revoke-uri=https://api.notion.com/v1/oauth/revoke",
                PREFIX + "api-version=2026-03-11",
                PREFIX + "cookie-encryption-key-base64=" + COOKIE_SECRET,
                PREFIX + "attempt-ttl=5m",
                PREFIX + "frontend-base-uri=http://localhost:3000",
                PREFIX + "cookie-secure=false",
                PREFIX + "allowed-return-paths[0]=/notion/complete",
                PREFIX + "allowed-return-paths[1]=/settings/integrations",
                "integration.notion.token-encryption.key-base64=" + TOKEN_ENCRYPTION_KEY,
                "integration.notion.api.base-uri=https://api.notion.com",
                "integration.notion.http.connect-timeout=3s",
                "integration.notion.http.read-timeout=5s"
        };
    }

    /** 설정 실패의 중첩 원인까지 포함해 Secret 노출 여부를 검사할 문자열을 만든다. */
    private String stackTraceOf(Throwable failure) {
        StringWriter output = new StringWriter();
        failure.printStackTrace(new PrintWriter(output));
        return output.toString();
    }
}
