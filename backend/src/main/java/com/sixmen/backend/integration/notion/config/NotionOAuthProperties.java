package com.sixmen.backend.integration.notion.config;

import java.net.URI;
import java.time.Duration;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 외부 환경에서 주입되는 Notion OAuth 설정을 애플리케이션 타입으로 변환한다.
 * => Notion OAuth에 필요한 설정을 하나의 객체로 모아주는 클래스
 *
 * 보안 주의:
 * client secret과 쿠키 암호화 키는 문자열 표현과 검증 예외에 원문을 포함하지 않는다.
 */
@ConfigurationProperties(prefix = "integration.notion.oauth")
public record NotionOAuthProperties(
        String clientId, // Notion이 우리 서비스를 구분하는 공개 식별자
        String clientSecret, // 우리 백엔드가 실제 소유자임을 증명하는 비밀값
        URI redirectUri, // 사용자가 Notion에서 승인을 끝낸 후 돌아오는 백엔드 주소
        URI authorizationUri, // 사용자를 Notion 승인 화면으로 보낼 주소
        URI tokenUri, // access token을 refresh token으로 바꾸는 Notion 서버 주소
        URI revokeUri, // 연결 해제 시 access token을 폐기하는 Notion 서버 주소
        String apiVersion,
        String cookieEncryptionKeyBase64, // OAuth 시도 정보를 쿠키에 저장할 때 암호화 하는 키
        Duration attemptTtl, // OAuth 시도가 얼마나 오래 유효한지
        URI frontendBaseUri, // 사용자를 돌려보낼 프론트엔드 주소
        boolean cookieSecure, // HTTPS 환경에서만 OAuth 쿠키를 전송할지 여부
        Set<String> allowedReturnPaths // OAuth 완료 후 이동할 수 있는 프론트 내부 경로 목록 (오픈 리다이렉트 공격 막기 위함)
) {

    private static final Duration MAX_ATTEMPT_TTL = Duration.ofMinutes(5);

    /**
     * 바인딩된 설정을 검증해 잘못된 환경에서는 애플리케이션 시작을 중단한다.
     *
     * 처리 흐름:
     * 1. 필수 문자열과 URI의 존재 여부를 확인한다.
     * 2. URI별로 허용된 scheme과 절대 주소 여부를 확인한다.
     * 3. OAuth 시도 수명과 프론트엔드 내부 복귀 경로를 확인한다.
     *
     * 실패 조건:
     * 검증 메시지에는 설정 이름만 포함하며 Secret의 실제 값은 포함하지 않는다.
     */
    public NotionOAuthProperties {
        requireText(clientId, "clientId");
        requireText(clientSecret, "clientSecret");
        requireText(apiVersion, "apiVersion");
        requireText(cookieEncryptionKeyBase64, "cookieEncryptionKeyBase64");

        requireHttpUri(redirectUri, "redirectUri");
        requireHttpsUri(authorizationUri, "authorizationUri");
        requireHttpsUri(tokenUri, "tokenUri");
        requireHttpsUri(revokeUri, "revokeUri");
        requireHttpUri(frontendBaseUri, "frontendBaseUri");
        requireAttemptTtl(attemptTtl);
        allowedReturnPaths = validateReturnPaths(allowedReturnPaths);
    }

    /**
     * 설정 객체의 안전한 문자열 표현을 반환한다.
     *
     * 보안 주의:
     * 로그와 디버거에서 자동 호출될 수 있으므로 두 Secret 필드는 항상 마스킹한다.
     */
    @Override
    public String toString() {
        return "NotionOAuthProperties[clientId=" + clientId
                + ", clientSecret=***"
                + ", redirectUri=" + redirectUri
                + ", authorizationUri=" + authorizationUri
                + ", tokenUri=" + tokenUri
                + ", revokeUri=" + revokeUri
                + ", apiVersion=" + apiVersion
                + ", cookieEncryptionKeyBase64=***"
                + ", attemptTtl=" + attemptTtl
                + ", frontendBaseUri=" + frontendBaseUri
                + ", cookieSecure=" + cookieSecure
                + ", allowedReturnPaths=" + allowedReturnPaths + "]";
    }

    /** 필수 문자열이 없을 때 값 대신 설정 이름만 포함한 예외를 발생시킨다. */
    private static void requireText(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(propertyName + " 설정은 비어 있을 수 없습니다.");
        }
    }

    /** redirect와 frontend 주소가 절대 HTTP 또는 HTTPS URI인지 확인한다. */
    private static void requireHttpUri(URI uri, String propertyName) {
        if (!isAbsoluteNetworkUri(uri)
                || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException(propertyName + " 설정은 절대 HTTP 또는 HTTPS URI여야 합니다.");
        }
    }

    /** OAuth provider endpoint가 암호화 통신을 사용하는 절대 HTTPS URI인지 확인한다. */
    private static void requireHttpsUri(URI uri, String propertyName) {
        if (!isAbsoluteNetworkUri(uri) || !"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException(propertyName + " 설정은 절대 HTTPS URI여야 합니다.");
        }
    }

    /** scheme뿐 아니라 실제 host가 있는 네트워크 URI인지 판별한다. */
    private static boolean isAbsoluteNetworkUri(URI uri) {
        return uri != null && uri.isAbsolute() && uri.getHost() != null;
    }

    /** OAuth 시도 정보의 수명이 0초 초과 5분 이하인지 확인한다. */
    private static void requireAttemptTtl(Duration attemptTtl) {
        if (attemptTtl == null || attemptTtl.isZero() || attemptTtl.isNegative()
                || attemptTtl.compareTo(MAX_ATTEMPT_TTL) > 0) {
            throw new IllegalArgumentException("attemptTtl 설정은 0초 초과 5분 이하여야 합니다.");
        }
    }

    /**
     * 프론트엔드 복귀 대상을 외부 주소가 아닌 순수 내부 경로로 제한한다.
     *
     * 반환:
     * 호출 이후 외부에서 목록을 변경하지 못하도록 복사한 Set을 반환한다.
     */
    private static Set<String> validateReturnPaths(Set<String> paths) {
        if (paths == null || paths.isEmpty()) {
            throw new IllegalArgumentException("allowedReturnPaths 설정은 하나 이상 필요합니다.");
        }
        for (String path : paths) {
            if (!isInternalPath(path)) {
                throw new IllegalArgumentException("allowedReturnPaths 설정은 '/' 하나로 시작하는 내부 경로여야 합니다.");
            }
        }
        return Set.copyOf(paths);
    }

    /** scheme, host, query와 fragment가 없는 내부 경로인지 판별한다. */
    private static boolean isInternalPath(String path) {
        if (path == null || !path.startsWith("/") || path.startsWith("//")) {
            return false;
        }
        try {
            URI uri = URI.create(path);
            return !uri.isAbsolute()
                    && uri.getRawAuthority() == null
                    && uri.getRawQuery() == null
                    && uri.getRawFragment() == null
                    && path.equals(uri.getRawPath());
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
