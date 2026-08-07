package com.sixmen.backend.integration.jira.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Jira 연동 설정. ({@code app.integration.jira})
 *
 * @param authBaseUrl        토큰 발급·갱신용 {@code https://auth.atlassian.com}
 * @param apiBaseUrl         API 호출용 {@code https://api.atlassian.com}.
 *                           실제 Jira 호출 base는 {@code {apiBaseUrl}/ex/jira/{cloudId}}다.
 * @param clientId           OAuth 앱 Client ID
 * @param clientSecret       OAuth 앱 Client Secret (로그·응답에 노출 금지)
 * @param redirectUri        Atlassian 콘솔에 등록한 콜백 주소와 <b>완전히 동일</b>해야 한다
 * @param successRedirectUri 연동 성공 후 사용자를 돌려보낼 프론트 주소
 * @param failureRedirectUri 연동 실패 후 사용자를 돌려보낼 프론트 주소
 * @param scopes             공백 구분 스코프 문자열 (웹훅 스코프는 제외하고 적는다)
 * @param webhook            동적 웹훅 설정 (3단계)
 */
@ConfigurationProperties(prefix = "app.integration.jira")
public record JiraProperties(
        String authBaseUrl,
        String apiBaseUrl,
        String clientId,
        String clientSecret,
        String redirectUri,
        String successRedirectUri,
        String failureRedirectUri,
        String scopes,
        Webhook webhook
) {

    /** 웹훅 등록·갱신에 필요한 추가 스코프. 켤 때만 동의 요청에 포함한다. */
    private static final String WEBHOOK_SCOPE = "manage:jira-webhook";

    /**
     * 동적 웹훅 설정.
     *
     * <p><b>기본값은 비활성</b>이다. 켜려면 세 가지가 모두 준비돼야 한다.
     * <ol>
     *   <li>Atlassian 콘솔 Permissions에 {@code manage:jira-webhook} 추가</li>
     *   <li>{@code publicBaseUrl}에 <b>공인 HTTPS 주소</b> 설정 (Jira가 localhost로는 호출하지 못한다)</li>
     *   <li>기존 연동 사용자의 <b>재동의</b> — 스코프가 늘었으므로 기존 토큰으로는 등록이 실패한다</li>
     * </ol>
     *
     * @param enabled       false면 등록·갱신을 건너뛰고 폴링만으로 동작한다 (graceful degradation)
     * @param publicBaseUrl Jira가 호출할 수 있는 우리 서버의 공인 주소. 예) ngrok 터널 주소
     * @param events        구독할 이벤트. 동적 웹훅은 이슈·코멘트·워크로그 계열만 지원한다
     */
    public record Webhook(
            boolean enabled,
            String publicBaseUrl,
            java.util.List<String> events
    ) {
    }

    /** yml의 폴딩 블록(&gt;-)에서 줄바꿈이 섞여 들어올 수 있어 공백 1칸으로 정규화한다. */
    public String normalizedScopes() {
        String base = scopes == null ? "" : scopes.trim().replaceAll("\\s+", " ");
        if (webhookEnabled()) {
            return base + " " + WEBHOOK_SCOPE;
        }
        return base;
    }

    public boolean webhookEnabled() {
        return webhook != null && webhook.enabled();
    }

    /**
     * 웹훅 수신 URL. {@code {publicBaseUrl}/api/jira/webhooks/{token}}
     *
     * <p>Jira 웹훅에는 {@code X-Gitlab-Token} 같은 서명 헤더가 없으므로, 추측 불가능한 토큰을
     * <b>경로에 넣어</b> 발신자를 검증한다.
     */
    public String webhookUrl(String token) {
        String base = webhook.publicBaseUrl();
        String trimmed = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return trimmed + "/api/jira/webhooks/" + token;
    }
}
