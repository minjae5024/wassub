package com.sixmen.backend.integration.notion.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Notion 토큰 암호화 키의 설정 바인딩과 민감정보 보호 규칙을 검증한다. */
class NotionTokenEncryptionPropertiesTest {

    private static final String PREFIX = "integration.notion.token-encryption.";
    private static final String COOKIE_KEY_BASE64 = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String TOKEN_KEY_BASE64 = Base64.getEncoder().encodeToString(new byte[] {
            1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    });

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(NotionOAuthConfiguration.class)
            .withPropertyValues(validProperties());

    /**
     * 검증 상황: 32바이트 AES 키를 Base64 환경 변수 형식으로 제공한다.
     *
     * 기대 결과: 애플리케이션 시작 전에 설정 객체로 바인딩되어 이후 암호화 Bean 조립에 사용할 수 있다.
     */
    @Test
    void bindsValidTokenEncryptionConfiguration() {
        contextRunner.run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            assertThat(context.getBean(NotionTokenEncryptionProperties.class).keyBase64())
                    .isEqualTo(TOKEN_KEY_BASE64);
        });
    }

    /**
     * 검증 상황: AES-256에 부족한 길이의 키를 설정한다.
     *
     * 기대 결과: 실제 키 값 없이 시작을 거부해 잘못된 키로 토큰을 저장하는 상황을 막는다.
     */
    @Test
    void rejectsKeyThatDoesNotDecodeToThirtyTwoBytes() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> new NotionTokenEncryptionProperties(shortKey))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(shortKey);
    }

    /**
     * 검증 상황: 설정 객체가 로그 메시지에 문자열로 포함된다.
     *
     * 기대 결과: 운영 로그 경로를 통한 암호화 키 유출을 막기 위해 실제 키 대신 마스킹 값만 남는다.
     */
    @Test
    void masksEncryptionKeyInToString() {
        NotionTokenEncryptionProperties properties = new NotionTokenEncryptionProperties(TOKEN_KEY_BASE64);

        assertThat(properties.toString())
                .doesNotContain(TOKEN_KEY_BASE64)
                .contains("***");
    }

    /**
     * 검증 상황: 쿠키와 데이터베이스 token 암호화에 같은 키를 주입한다.
     *
     * 검증 이유: 쿠키 키가 유출된 경우의 영향 범위가 저장 token까지 확장되지 않도록 애플리케이션 시작을 중단해야 한다.
     *
     * 기대 결과: 실제 키 문자열을 포함하지 않는 설정 실패가 발생한다.
     */
    @Test
    void rejectsTokenKeyThatMatchesCookieEncryptionKey() {
        contextRunner
                .withPropertyValues(PREFIX + "key-base64=" + COOKIE_KEY_BASE64)
                .run(context -> {
                    assertThat(context.getStartupFailure()).isNotNull();
                    assertThat(context.getStartupFailure().getMessage())
                            .doesNotContain(COOKIE_KEY_BASE64);
                });
    }

    /** 토큰 암호화 설정만 검증하기 위한 최소 OAuth 의존 설정과 정상 키를 함께 제공한다. */
    private String[] validProperties() {
        return new String[] {
                "integration.notion.oauth.client-id=test-client-id",
                "integration.notion.oauth.client-secret=test-client-secret",
                "integration.notion.oauth.redirect-uri=http://localhost:8080/api/notion/oauth/callback",
                "integration.notion.oauth.authorization-uri=https://api.notion.com/v1/oauth/authorize",
                "integration.notion.oauth.token-uri=https://api.notion.com/v1/oauth/token",
                "integration.notion.oauth.revoke-uri=https://api.notion.com/v1/oauth/revoke",
                "integration.notion.oauth.api-version=2026-03-11",
                "integration.notion.oauth.cookie-encryption-key-base64=" + COOKIE_KEY_BASE64,
                "integration.notion.oauth.attempt-ttl=5m",
                "integration.notion.oauth.frontend-base-uri=http://localhost:3000",
                "integration.notion.oauth.cookie-secure=false",
                "integration.notion.oauth.allowed-return-paths=/notion/complete",
                "integration.notion.api.base-uri=https://api.notion.com",
                PREFIX + "key-base64=" + TOKEN_KEY_BASE64,
                "integration.notion.http.connect-timeout=3s",
                "integration.notion.http.read-timeout=5s"
        };
    }
}
