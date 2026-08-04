package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.client.NotionApiClient;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionBotUser;
import com.sixmen.backend.integration.notion.client.NotionCreatedPage;
import com.sixmen.backend.integration.notion.client.NotionDatabaseResource;
import com.sixmen.backend.integration.notion.client.NotionPageSearchResult;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import java.time.Duration;
import java.util.Objects;
import java.util.function.Function;

/** Notion API 401을 token refresh와 정확히 한 번의 재시도로 조율한다. */
public final class NotionApiService {

    private final NotionAccessTokenService accessTokenService;
    private final NotionApiClient apiClient;
    private final NotionTokenRefreshService tokenRefreshService;
    private final NotionRetrySleeper retrySleeper;

    /** token snapshot 조회, provider Client 호출, stale 401 refresh 경계를 주입받는다. */
    public NotionApiService(
            NotionAccessTokenService accessTokenService,
            NotionApiClient apiClient,
            NotionTokenRefreshService tokenRefreshService,
            NotionRetrySleeper retrySleeper
    ) {
        this.accessTokenService = Objects.requireNonNull(accessTokenService, "accessTokenService");
        this.apiClient = Objects.requireNonNull(apiClient, "apiClient");
        this.tokenRefreshService = Objects.requireNonNull(tokenRefreshService, "tokenRefreshService");
        this.retrySleeper = Objects.requireNonNull(retrySleeper, "retrySleeper");
    }

    /**
     * 현재 연결의 bot 정보를 조회하고 첫 401에 한해 최신 token으로 한 번만 재시도한다.
     * 두 번째 401은 추가 refresh를 막기 위해 재인증 필요 상태로만 변환한다.
     */
    public NotionBotUser retrieveCurrentBot(Long serviceWorkspaceId) {
        return executeWithRecovery(serviceWorkspaceId, apiClient::retrieveCurrentBot);
    }

    /** page 검색에도 다른 Notion 호출과 동일한 복구 정책을 적용한다. */
    public NotionPageSearchResult searchPages(Long serviceWorkspaceId, String query, String cursor, int pageSize) {
        return executeWithRecovery(
                serviceWorkspaceId,
                accessToken -> apiClient.searchPages(accessToken, query, cursor, pageSize)
        );
    }

    /** page 단건 조회에도 다른 Notion 호출과 동일한 복구 정책을 적용한다. */
    public NotionPageSummary retrievePage(Long serviceWorkspaceId, String pageId) {
        return executeWithRecovery(serviceWorkspaceId, accessToken -> apiClient.retrievePage(accessToken, pageId));
    }

    /** 페이지 Markdown 조회에도 공통 401·429 제한 복구 정책을 적용한다. */
    public String retrievePageMarkdown(Long serviceWorkspaceId, String pageId) {
        return executeWithRecovery(
                serviceWorkspaceId,
                accessToken -> apiClient.retrievePageMarkdown(accessToken, pageId));
    }

    /** 새 Database를 만들며 401 갱신과 429 대기를 각각 한 번만 허용한다. */
    public NotionDatabaseResource createDatabase(
            Long serviceWorkspaceId,
            String parentPageId,
            NotionDatabasePurpose purpose
    ) {
        return executeWithRecovery(
                serviceWorkspaceId,
                accessToken -> apiClient.createDatabase(accessToken, parentPageId, purpose)
        );
    }

    /** Page 생성도 token refresh와 rate-limit recovery를 공통 provider 경계에서 적용한다. */
    public NotionCreatedPage createPage(
            Long serviceWorkspaceId,
            String dataSourceId,
            String titlePropertyName,
            String title,
            String markdown
    ) {
        return executeWithRecovery(
                serviceWorkspaceId,
                accessToken -> apiClient.createPage(accessToken, dataSourceId, titlePropertyName, title, markdown)
        );
    }

    /** 기존 Database를 조회하며 다른 Notion 호출과 동일한 제한 복구 정책을 적용한다. */
    public NotionDatabaseResource retrieveDatabase(Long serviceWorkspaceId, String databaseId) {
        return executeWithRecovery(serviceWorkspaceId, accessToken -> apiClient.retrieveDatabase(accessToken, databaseId));
    }

    /**
     * 401 token 갱신과 429 rate-limit 대기를 서로 독립적으로 한 번씩만 허용한다.
     * 같은 실패가 반복되면 추가 provider 호출 없이 인증 실패를 변환하거나 원래 예외를 전파한다.
     */
    private <T> T executeWithRecovery(Long serviceWorkspaceId, Function<String, T> request) {
        NotionAccessTokenSnapshot snapshot = accessTokenService.load(serviceWorkspaceId);
        boolean tokenRefreshed = false;
        boolean rateLimitRetried = false;

        while (true) {
            try {
                return request.apply(snapshot.accessToken());
            } catch (NotionApiException exception) {
                if (exception.failure() == NotionApiFailure.UNAUTHORIZED) {
                    if (tokenRefreshed) {
                        throw new NotionConnectionUnavailableException();
                    }
                    refreshToken(serviceWorkspaceId, snapshot);
                    snapshot = accessTokenService.load(serviceWorkspaceId);
                    tokenRefreshed = true;
                    continue;
                }
                if (exception.failure() == NotionApiFailure.RATE_LIMITED && !rateLimitRetried) {
                    retrySleeper.sleep(exception.retryAfter().orElse(Duration.ofSeconds(1)));
                    rateLimitRetried = true;
                    continue;
                }
                throw exception;
            }
        }
    }

    /** 최초 실패에 사용한 암호문과 저장소 값이 같을 때만 token을 교체한다. */
    private void refreshToken(Long serviceWorkspaceId, NotionAccessTokenSnapshot snapshot) {
        NotionTokenRefreshOutcome refreshOutcome = tokenRefreshService.refreshIfUnchanged(
                serviceWorkspaceId,
                snapshot.accessTokenCiphertext()
        );
        if (refreshOutcome != NotionTokenRefreshOutcome.REFRESHED
                && refreshOutcome != NotionTokenRefreshOutcome.ALREADY_REFRESHED) {
            throw new NotionConnectionUnavailableException();
        }
    }
}
