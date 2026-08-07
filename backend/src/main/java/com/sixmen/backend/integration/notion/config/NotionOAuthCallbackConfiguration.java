package com.sixmen.backend.integration.notion.config;

import com.sixmen.backend.integration.notion.client.NotionTokenClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeClient;
import com.sixmen.backend.integration.notion.client.NotionApiClient;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieRepository;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import com.sixmen.backend.integration.notion.service.NotionAccessTokenService;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.integration.notion.service.NotionConnectionDisconnectService;
import com.sixmen.backend.integration.notion.service.NotionConnectionDisconnectTransactionService;
import com.sixmen.backend.integration.notion.service.NotionConnectionService;
import com.sixmen.backend.integration.notion.service.NotionOAuthCallbackRedirectFactory;
import com.sixmen.backend.integration.notion.service.NotionOAuthCallbackService;
import com.sixmen.backend.integration.notion.service.NotionRetrySleeper;
import com.sixmen.backend.integration.notion.service.NotionTokenRefreshService;
import com.sixmen.backend.integration.notion.service.NotionWorkspaceResourceResetService;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** callback 전용 Service와 연결 저장 경계를 기존 Notion Bean에 조립한다. */
@Configuration(proxyBeanMethods = false)
public class NotionOAuthCallbackConfiguration {

    /** token 암호화와 사용자별 연결 upsert를 하나의 트랜잭션 경계로 조립한다. */
    @Bean
    public NotionConnectionService notionConnectionService(
            NotionConnectionRepository repository,
            NotionTokenCipher notionTokenCipher,
            NotionWorkspaceResourceResetService resourceResetService,
            Clock notionOAuthClock
    ) {
        return new NotionConnectionService(
                repository, notionTokenCipher, resourceResetService, notionOAuthClock);
    }

    /** 설정에 등록된 프런트 내부 경로만 사용하는 redirect Factory를 등록한다. */
    @Bean
    public NotionOAuthCallbackRedirectFactory notionOAuthCallbackRedirectFactory(NotionOAuthProperties properties) {
        return new NotionOAuthCallbackRedirectFactory(properties);
    }

    /** 검증·교환·저장 순서를 담당하는 callback Service를 등록한다. */
    @Bean
    public NotionOAuthCallbackService notionOAuthCallbackService(
            NotionOAuthAttemptCookieRepository cookieRepository,
            NotionTokenClient tokenClient,
            NotionConnectionService connectionService,
            NotionOAuthCallbackRedirectFactory redirectFactory,
            WorkspaceAuthorizationService authorizationService
    ) {
        return new NotionOAuthCallbackService(
                cookieRepository,
                tokenClient,
                connectionService,
                redirectFactory,
                authorizationService
        );
    }

    /** 9단계의 401 처리에서 호출할 사용자별 token 갱신 경계를 등록한다. */
    @Bean
    public NotionTokenRefreshService notionTokenRefreshService(
            NotionConnectionRepository repository,
            NotionTokenCipher cipher,
            NotionTokenRefreshClient client,
            Clock notionOAuthClock
    ) {
        return new NotionTokenRefreshService(repository, cipher, client, notionOAuthClock);
    }

    /** provider token 폐기와 로컬 연결 삭제의 순서를 보장할 해제 Service를 등록한다. */
    @Bean
    public NotionConnectionDisconnectTransactionService notionConnectionDisconnectTransactionService(
            NotionConnectionRepository repository,
            NotionWorkspaceResourceResetService resourceResetService,
            Clock notionOAuthClock
    ) {
        return new NotionConnectionDisconnectTransactionService(
                repository, resourceResetService, notionOAuthClock);
    }

    @Bean
    public NotionConnectionDisconnectService notionConnectionDisconnectService(
            NotionConnectionDisconnectTransactionService transactionService,
            NotionTokenCipher cipher,
            NotionTokenRevokeClient client
    ) {
        return new NotionConnectionDisconnectService(transactionService, cipher, client);
    }

    /** 활성 연결의 access token을 후속 provider 호출용 snapshot으로 복원하는 경계를 등록한다. */
    @Bean
    public NotionAccessTokenService notionAccessTokenService(
            NotionConnectionRepository repository,
            NotionTokenCipher cipher
    ) {
        return new NotionAccessTokenService(repository, cipher);
    }

    /** 첫 401의 refresh와 최신 token 단일 재시도를 조율하는 Service를 등록한다. */
    @Bean
    public NotionApiService notionApiService(
            NotionAccessTokenService accessTokenService,
            NotionApiClient apiClient,
            NotionTokenRefreshService tokenRefreshService,
            NotionRetrySleeper notionRetrySleeper
    ) {
        return new NotionApiService(accessTokenService, apiClient, tokenRefreshService, notionRetrySleeper);
    }

    /** 실제 운영 호출에서는 지정된 rate-limit 기간을 대기하고 interrupt 상태를 보존한다. */
    @Bean
    public NotionRetrySleeper notionRetrySleeper() {
        return duration -> {
            try {
                Thread.sleep(duration.toMillis());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new NotionApiException(NotionApiFailure.NETWORK_ERROR, exception);
            }
        };
    }
}
