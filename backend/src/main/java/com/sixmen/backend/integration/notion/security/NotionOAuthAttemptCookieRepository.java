package com.sixmen.backend.integration.notion.security;

import com.sixmen.backend.integration.notion.domain.NotionOAuthAttempt;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

/** Notion OAuth 시도를 callback 전용 HttpOnly 쿠키에 저장하고 한 번만 소비한다. */
public final class NotionOAuthAttemptCookieRepository {

    public static final String COOKIE_NAME = "notion_oauth_attempt";

    private final NotionOAuthAttemptCookieCodec codec;
    private final Clock clock;
    private final boolean cookieSecure;
    private final String callbackPath;

    /** Codec, 현재 시각, Secure 여부와 callback 경로를 주입받는다. */
    public NotionOAuthAttemptCookieRepository(
            NotionOAuthAttemptCookieCodec codec,
            Clock clock,
            boolean cookieSecure,
            String callbackPath
    ) {
        this.codec = Objects.requireNonNull(codec, "codec");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.cookieSecure = cookieSecure;
        if (callbackPath == null || !callbackPath.startsWith("/") || callbackPath.startsWith("//")) {
            throw new IllegalArgumentException("callbackPath는 내부 절대 경로여야 합니다.");
        }
        this.callbackPath = callbackPath;
    }

    /**
     * OAuth 시도를 암호화하고 남은 유효시간을 Max-Age로 설정해 응답에 추가한다.
     *
     * 실패 조건:
     * 이미 만료된 시도는 브라우저에 저장하지 않는다.
     */
    public void save(NotionOAuthAttempt attempt, HttpServletResponse response) {
        Objects.requireNonNull(attempt, "attempt");
        Objects.requireNonNull(response, "response");
        Instant now = clock.instant();
        if (attempt.isExpired(now)) {
            throw new ExpiredNotionOAuthAttemptException();
        }
        long remainingSeconds = Duration.between(now, attempt.expiresAt()).getSeconds();
        addCookie(response, codec.encode(attempt), remainingSeconds);
    }

    /**
     * callback 요청의 OAuth 시도 쿠키를 한 번만 소비한다.
     *
     * 처리 흐름:
     * 1. 대상 쿠키가 없으면 빈 결과를 반환한다.
     * 2. 쿠키가 있으면 이후 검증 성공 여부와 관계없이 삭제 응답을 먼저 추가한다.
     * 3. Codec으로 복호화하고 현재 시각 기준 만료 여부를 확인한다.
     */
    public Optional<NotionOAuthAttempt> consume(
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(response, "response");
        Optional<String> encodedCookie = findCookieValue(request);
        if (encodedCookie.isEmpty()) {
            return Optional.empty();
        }

        addCookie(response, "", 0);
        NotionOAuthAttempt attempt = codec.decode(encodedCookie.get());
        if (attempt.isExpired(clock.instant())) {
            throw new ExpiredNotionOAuthAttemptException();
        }
        return Optional.of(attempt);
    }

    /** 요청의 쿠키 배열에서 Notion OAuth 시도 쿠키 값만 찾는다. */
    private Optional<String> findCookieValue(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        return Arrays.stream(cookies)
                .filter(cookie -> COOKIE_NAME.equals(cookie.getName()))
                .map(Cookie::getValue)
                .findFirst();
    }

    /** Domain 없이 callback Path와 보안 속성을 고정한 Set-Cookie 헤더를 추가한다. */
    private void addCookie(HttpServletResponse response, String value, long maxAgeSeconds) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .path(callbackPath)
                .maxAge(maxAgeSeconds)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
