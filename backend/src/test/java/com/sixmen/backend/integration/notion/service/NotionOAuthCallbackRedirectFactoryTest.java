package com.sixmen.backend.integration.notion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.net.URI;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** callback 결과가 허용된 프런트 내부 경로와 안전한 사유만 포함하는지 검증한다. */
class NotionOAuthCallbackRedirectFactoryTest {

    private final NotionOAuthCallbackRedirectFactory factory =
            new NotionOAuthCallbackRedirectFactory(properties());

    /** 성공 redirect는 원래 returnPath를 유지하고 연결 완료 상태만 쿼리에 추가해야 한다. */
    @Test
    void createsSuccessRedirectForAllowedReturnPath() {
        assertThat(factory.success("/settings/integrations").toString())
                .isEqualTo("https://app.example.com/settings/integrations?notion=connected");
    }

    /** 실패 redirect는 외부 오류 원문 대신 사전에 정의된 사유만 노출해야 한다. */
    @Test
    void createsFailureRedirectWithSafeReason() {
        assertThat(factory.failure("/settings/integrations", NotionOAuthCallbackFailureReason.ACCESS_DENIED).toString())
                .isEqualTo("https://app.example.com/settings/integrations?notion=failed&reason=ACCESS_DENIED");
    }

    /** 설정 허용 목록과 정확히 일치하지 않는 경로는 open redirect 방지를 위해 거부해야 한다. */
    @Test
    void rejectsUnlistedReturnPath() {
        assertThatThrownBy(() -> factory.success("//evil.example"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** 실제 Secret을 사용하지 않고 redirect 생성에 필요한 정상 OAuth 설정을 만든다. */
    private NotionOAuthProperties properties() {
        return new NotionOAuthProperties(
                "client", "secret", URI.create("https://api.example.com/api/notion/oauth/callback"),
                URI.create("https://api.notion.com/v1/oauth/authorize"),
                URI.create("https://api.notion.com/v1/oauth/token"), URI.create("https://api.notion.com/v1/oauth/revoke"),
                "2026-03-11", "cookie-key",
                Duration.ofMinutes(5), URI.create("https://app.example.com"), true,
                Set.of("/settings/integrations")
        );
    }
}
