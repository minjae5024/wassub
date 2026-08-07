package com.sixmen.backend.integration.notion.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.notion.client.NotionAuthorizationUrlFactory;
import com.sixmen.backend.integration.notion.client.NotionApiClient;
import com.sixmen.backend.integration.notion.client.NotionTokenClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeClient;
import com.sixmen.backend.integration.notion.domain.NotionOAuthAttemptFactory;
import com.sixmen.backend.integration.notion.domain.OAuthStateGenerator;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieCodec;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieRepository;
import com.sixmen.backend.integration.notion.service.NotionOAuthStartService;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

/** 4-B 시작 흐름에 필요한 필수 객체가 Spring Bean으로 조립되는지 검증한다. */
class NotionOAuthConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(NotionOAuthConfiguration.class)
            .withPropertyValues(
                    "integration.notion.oauth.client-id=test-client-id",
                    "integration.notion.oauth.client-secret=test-client-secret",
                    "integration.notion.oauth.redirect-uri=http://localhost:8080/api/notion/oauth/callback",
                    "integration.notion.oauth.authorization-uri=https://api.notion.com/v1/oauth/authorize",
                    "integration.notion.oauth.token-uri=https://api.notion.com/v1/oauth/token",
                    "integration.notion.oauth.revoke-uri=https://api.notion.com/v1/oauth/revoke",
                    "integration.notion.oauth.api-version=2026-03-11",
                    "integration.notion.oauth.cookie-encryption-key-base64=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                    "integration.notion.oauth.attempt-ttl=5m",
                    "integration.notion.oauth.frontend-base-uri=http://localhost:3000",
                    "integration.notion.oauth.cookie-secure=false",
                    "integration.notion.oauth.allowed-return-paths=/notion/complete",
                    "integration.notion.token-encryption.key-base64=AQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                    "integration.notion.http.connect-timeout=3s",
                    "integration.notion.http.read-timeout=5s",
                    "integration.notion.api.base-uri=https://api.notion.com"
            );

    /** OAuth 시작 Service와 모든 직접 의존성이 각각 하나의 Bean으로 등록되어야 한다. */
    @Test
    void assemblesOAuthStartFlowBeans() {
        contextRunner.run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            assertThat(context).hasSingleBean(Clock.class);
            assertThat(context).hasSingleBean(OAuthStateGenerator.class);
            assertThat(context).hasSingleBean(NotionOAuthAttemptFactory.class);
            assertThat(context).hasSingleBean(NotionOAuthAttemptCookieCodec.class);
            assertThat(context).hasSingleBean(NotionOAuthAttemptCookieRepository.class);
            assertThat(context).hasSingleBean(NotionAuthorizationUrlFactory.class);
            assertThat(context).hasSingleBean(NotionOAuthStartService.class);
        });
    }

    /** Spring이 제공하는 RestClient Builder와 Notion 설정으로 token 교환 Client가 조립되어야 한다. */
    @Test
    void assemblesNotionTokenClientBean() {
        contextRunner.run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            assertThat(context).hasSingleBean(RestClient.Builder.class);
            assertThat(context).hasSingleBean(NotionTokenClient.class);
        });
    }

    /** revoke Client Bean이 하나만 등록되는지 검증한다. */
    @Test
    void registersNotionTokenRevokeClientBean() {
        contextRunner.run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            assertThat(context).hasSingleBean(NotionTokenRevokeClient.class);
        });
    }

    /** resource API Client도 OAuth token Client와 같은 Notion 전용 timeout Builder로 조립해야 한다. */
    @Test
    void assemblesNotionApiClientBean() {
        contextRunner.run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            assertThat(context).hasSingleBean(NotionApiClient.class);
        });
    }
}
