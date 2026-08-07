package com.sixmen.backend.integration.notion.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.sixmen.backend.integration.notion.client.NotionTokenClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshClient;
import com.sixmen.backend.integration.notion.client.NotionApiClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeClient;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieRepository;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import com.sixmen.backend.integration.notion.service.NotionAccessTokenService;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.integration.notion.service.NotionConnectionDisconnectService;
import com.sixmen.backend.integration.notion.service.NotionConnectionDisconnectTransactionService;
import com.sixmen.backend.integration.notion.service.NotionRetrySleeper;
import com.sixmen.backend.integration.notion.service.NotionWorkspaceResourceResetService;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** callback과 후속 API 흐름에 필요한 Notion 연결 Service Bean 조립을 검증한다. */
class NotionOAuthCallbackConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(NotionOAuthCallbackConfiguration.class)
            .withBean(NotionConnectionRepository.class,
                    () -> mock(NotionConnectionRepository.class))
            .withBean(NotionTokenCipher.class, () -> mock(NotionTokenCipher.class))
            .withBean(NotionWorkspaceResourceResetService.class,
                    () -> mock(NotionWorkspaceResourceResetService.class))
            .withBean(NotionTokenClient.class, () -> mock(NotionTokenClient.class))
            .withBean(NotionTokenRefreshClient.class,
                    () -> mock(NotionTokenRefreshClient.class))
            .withBean(NotionTokenRevokeClient.class,
                    () -> mock(NotionTokenRevokeClient.class))
            .withBean(NotionApiClient.class, () -> mock(NotionApiClient.class))
            .withBean(NotionOAuthAttemptCookieRepository.class,
                    () -> mock(NotionOAuthAttemptCookieRepository.class))
            .withBean(WorkspaceAuthorizationService.class,
                    () -> mock(WorkspaceAuthorizationService.class))
            .withBean(Clock.class, Clock::systemUTC)
            .withBean(NotionOAuthProperties.class, this::oauthProperties);

    /** 저장된 access token을 조회·복호화하는 Service를 단일 Bean으로 등록해야 한다. */
    @Test
    void assemblesNotionAccessTokenServiceBean() {
        contextRunner.run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            assertThat(context).hasSingleBean(NotionAccessTokenService.class);
        });
    }

    /** 401 refresh와 단일 재시도를 조율하는 Service를 단일 Bean으로 등록해야 한다. */
    @Test
    void assemblesNotionApiServiceBean() {
        contextRunner.run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            assertThat(context).hasSingleBean(NotionApiService.class);
            assertThat(context).hasSingleBean(NotionRetrySleeper.class);
        });
    }

    /** 해제 요청도 token 경계를 직접 우회하지 않도록 Service Bean으로 조립한다. */
    @Test
    void assemblesNotionConnectionDisconnectServiceBean() {
        contextRunner.run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            assertThat(context).hasSingleBean(NotionConnectionDisconnectService.class);
            assertThat(context).hasSingleBean(NotionConnectionDisconnectTransactionService.class);
        });
    }

    private NotionOAuthProperties oauthProperties() {
        return new NotionOAuthProperties(
                "client-id",
                "client-secret",
                URI.create("http://localhost:8080/api/notion/oauth/callback"),
                URI.create("https://api.notion.com/v1/oauth/authorize"),
                URI.create("https://api.notion.com/v1/oauth/token"),
                URI.create("https://api.notion.com/v1/oauth/revoke"),
                "2026-03-11",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                Duration.ofMinutes(5),
                URI.create("http://localhost:3000"),
                false,
                Set.of("/notion/complete")
        );
    }
}
