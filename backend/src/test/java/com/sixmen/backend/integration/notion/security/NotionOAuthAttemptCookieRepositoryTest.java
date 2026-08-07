package com.sixmen.backend.integration.notion.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.domain.NotionOAuthAttempt;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** OAuth 시도 쿠키의 저장, 일회성 소비와 삭제 순서를 검증한다. */
class NotionOAuthAttemptCookieRepositoryTest {

    private static final String COOKIE_NAME = "notion_oauth_attempt";
    private static final String CALLBACK_PATH = "/api/notion/oauth/callback";
    private static final Instant CREATED_AT = Instant.parse("2026-07-22T00:00:00Z");
    private static final String KEY_BASE64 = Base64.getEncoder().encodeToString(new byte[32]);

    /** 저장된 쿠키 값을 다음 callback 요청에서 소비하면 원래 OAuth 시도가 복원되어야 한다. */
    @Test
    void savesAndConsumesAttempt() {
        NotionOAuthAttemptCookieRepository repository = repository(true, CREATED_AT);
        NotionOAuthAttempt attempt = activeAttempt();
        MockHttpServletResponse saveResponse = new MockHttpServletResponse();

        repository.save(attempt, saveResponse);
        MockHttpServletRequest request = requestWithCookie(cookieValue(saveResponse.getHeader("Set-Cookie")));
        MockHttpServletResponse consumeResponse = new MockHttpServletResponse();

        assertThat(repository.consume(request, consumeResponse)).contains(attempt);
        assertDeletionCookie(consumeResponse);
    }

    /** 저장 쿠키는 보안 속성, callback 전용 경로와 남은 유효시간을 가져야 하며 Domain을 지정하지 않는다. */
    @Test
    void setsRequiredCookieAttributesAndRemainingMaxAge() {
        NotionOAuthAttemptCookieRepository repository = repository(true, CREATED_AT);
        MockHttpServletResponse response = new MockHttpServletResponse();

        repository.save(activeAttempt(), response);
        String setCookie = response.getHeader("Set-Cookie");

        assertThat(setCookie)
                .contains(COOKIE_NAME + "=")
                .contains("HttpOnly")
                .contains("Secure")
                .contains("SameSite=Lax")
                .contains("Path=" + CALLBACK_PATH)
                .contains("Max-Age=300")
                .doesNotContain("Domain=");
    }

    /** 변조 쿠키는 복호화에 실패하더라도 재사용되지 않도록 삭제 응답을 먼저 설정해야 한다. */
    @Test
    void rejectsAndDeletesTamperedCookie() {
        NotionOAuthAttemptCookieRepository repository = repository(true, CREATED_AT);
        MockHttpServletResponse saveResponse = new MockHttpServletResponse();
        repository.save(activeAttempt(), saveResponse);
        String value = cookieValue(saveResponse.getHeader("Set-Cookie"));
        String tampered = tamperCiphertext(value);
        MockHttpServletResponse consumeResponse = new MockHttpServletResponse();

        assertThatThrownBy(() -> repository.consume(requestWithCookie(tampered), consumeResponse))
                .isInstanceOf(InvalidNotionOAuthAttemptCookieException.class);
        assertDeletionCookie(consumeResponse);
    }

    /** 정상 복호화된 Attempt라도 현재 시각이 만료 시각과 같거나 이후면 거부하고 쿠키를 삭제한다. */
    @Test
    void rejectsAndDeletesExpiredCookie() {
        Instant expiresAt = CREATED_AT.plusSeconds(300);
        NotionOAuthAttemptCookieRepository repository = repository(true, expiresAt);
        NotionOAuthAttempt expiredAttempt = activeAttempt();
        AesGcmNotionOAuthAttemptCookieCodec codec = new AesGcmNotionOAuthAttemptCookieCodec(KEY_BASE64);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> repository.consume(
                requestWithCookie(codec.encode(expiredAttempt)), response
        )).isInstanceOf(ExpiredNotionOAuthAttemptException.class);
        assertDeletionCookie(response);
    }

    /** 요청에 대상 쿠키가 없으면 삭제나 복호화를 시도하지 않고 빈 결과를 반환한다. */
    @Test
    void returnsEmptyWhenCookieDoesNotExist() {
        NotionOAuthAttemptCookieRepository repository = repository(true, CREATED_AT);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(repository.consume(new MockHttpServletRequest(), response)).isEmpty();
        assertThat(response.getHeader("Set-Cookie")).isNull();
    }

    /** 저장된 쿠키 원문에는 state를 포함한 도메인 평문이나 token·secret 문자열이 없어야 한다. */
    @Test
    void doesNotExposePlaintextTokenOrSecretInSavedCookie() {
        NotionOAuthAttemptCookieRepository repository = repository(false, CREATED_AT);
        MockHttpServletResponse response = new MockHttpServletResponse();

        repository.save(activeAttempt(), response);
        String setCookie = response.getHeader("Set-Cookie");

        assertThat(setCookie)
                .doesNotContain("sensitive-state")
                .doesNotContain("access-token")
                .doesNotContain("refresh-token")
                .doesNotContain("client-secret")
                .doesNotContain("Secure");
    }

    /** 고정된 현재 시각과 보안 설정으로 실제 AES-GCM Codec을 사용하는 Repository를 만든다. */
    private NotionOAuthAttemptCookieRepository repository(boolean secure, Instant now) {
        return new NotionOAuthAttemptCookieRepository(
                new AesGcmNotionOAuthAttemptCookieCodec(KEY_BASE64),
                Clock.fixed(now, ZoneOffset.UTC),
                secure,
                CALLBACK_PATH
        );
    }

    /** 테스트에서 사용하는 5분짜리 유효 OAuth 시도를 만든다. */
    private NotionOAuthAttempt activeAttempt() {
        return new NotionOAuthAttempt(
                "sensitive-state",
                42L,
                10L,
                "/notion/complete",
                CREATED_AT,
                CREATED_AT.plusSeconds(300)
        );
    }

    /** Set-Cookie 헤더에서 첫 번째 name=value의 value만 추출한다. */
    private String cookieValue(String setCookie) {
        int valueStart = setCookie.indexOf('=') + 1;
        int valueEnd = setCookie.indexOf(';', valueStart);
        return setCookie.substring(valueStart, valueEnd);
    }

    /** callback 요청에 암호화된 OAuth 시도 쿠키를 추가한다. */
    private MockHttpServletRequest requestWithCookie(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(COOKIE_NAME, value));
        return request;
    }

    /** Base64의 미사용 비트가 아니라 실제 ciphertext 첫 바이트를 변경해 변조를 결정적으로 재현한다. */
    private String tamperCiphertext(String encodedCookie) {
        String[] parts = encodedCookie.split("\\.", -1);
        byte[] ciphertext = Base64.getUrlDecoder().decode(parts[2]);
        ciphertext[0] ^= 1;
        return parts[0] + "." + parts[1] + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(ciphertext);
    }

    /** consume 결과가 callback 경로와 동일한 속성의 즉시 만료 쿠키인지 확인한다. */
    private void assertDeletionCookie(MockHttpServletResponse response) {
        assertThat(response.getHeader("Set-Cookie"))
                .contains(COOKIE_NAME + "=")
                .contains("Max-Age=0")
                .contains("HttpOnly")
                .contains("SameSite=Lax")
                .contains("Path=" + CALLBACK_PATH)
                .doesNotContain("Domain=");
    }
}
