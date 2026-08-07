package com.sixmen.backend.integration.jira.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.jira.config.JiraProperties.Webhook;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 웹훅 스코프는 <b>기능을 켤 때만</b> 동의 요청에 들어가야 한다.
 *
 * <p>항상 넣으면 콘솔에 {@code manage:jira-webhook}을 등록하지 않은 상태에서 동의 화면이
 * {@code invalid_scope}로 실패해 <b>연동 자체가 막힌다.</b>
 */
class JiraPropertiesTest {

    private JiraProperties properties(Webhook webhook) {
        return new JiraProperties(
                "https://auth.atlassian.com", "https://api.atlassian.com",
                "id", "secret",
                "http://localhost:8080/api/jira/oauth/callback",
                "http://localhost:3000/dashboard", "http://localhost:3000/dashboard?jira=failed",
                "read:jira-work\n  offline_access",
                webhook);
    }

    @Test
    @DisplayName("웹훅이 꺼져 있으면 manage:jira-webhook을 요청하지 않는다")
    void excludesWebhookScopeWhenDisabled() {
        String scopes = properties(new Webhook(false, "", List.of())).normalizedScopes();

        assertThat(scopes).isEqualTo("read:jira-work offline_access");
        assertThat(scopes).doesNotContain("manage:jira-webhook");
    }

    @Test
    @DisplayName("웹훅을 켜면 manage:jira-webhook이 추가된다")
    void includesWebhookScopeWhenEnabled() {
        String scopes = properties(new Webhook(true, "https://x.ngrok.io", List.of())).normalizedScopes();

        assertThat(scopes).isEqualTo("read:jira-work offline_access manage:jira-webhook");
    }

    @Test
    @DisplayName("webhook 설정 자체가 없어도 스코프 계산이 깨지지 않는다")
    void handlesMissingWebhookConfig() {
        assertThat(properties(null).normalizedScopes()).isEqualTo("read:jira-work offline_access");
        assertThat(properties(null).webhookEnabled()).isFalse();
    }

    @Test
    @DisplayName("수신 URL을 조립한다 (base url 끝 슬래시 유무와 무관)")
    void buildsWebhookUrl() {
        assertThat(properties(new Webhook(true, "https://x.ngrok.io", List.of())).webhookUrl("tok"))
                .isEqualTo("https://x.ngrok.io/api/jira/webhooks/tok");
        assertThat(properties(new Webhook(true, "https://x.ngrok.io/", List.of())).webhookUrl("tok"))
                .isEqualTo("https://x.ngrok.io/api/jira/webhooks/tok");
    }
}
