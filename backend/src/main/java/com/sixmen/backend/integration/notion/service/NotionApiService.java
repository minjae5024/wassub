package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.client.NotionApiClient;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionBotUser;
import com.sixmen.backend.integration.notion.client.NotionPageSearchResult;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import java.util.Objects;

/** Notion API 401을 token refresh와 정확히 한 번의 재시도로 조율한다. */
public final class NotionApiService {

    private final NotionAccessTokenService accessTokenService;
    private final NotionApiClient apiClient;
    private final NotionTokenRefreshService tokenRefreshService;

    /** token snapshot 조회, provider Client 호출, stale 401 refresh 경계를 주입받는다. */
    public NotionApiService(
            NotionAccessTokenService accessTokenService,
            NotionApiClient apiClient,
            NotionTokenRefreshService tokenRefreshService
    ) {
        this.accessTokenService = Objects.requireNonNull(accessTokenService, "accessTokenService");
        this.apiClient = Objects.requireNonNull(apiClient, "apiClient");
        this.tokenRefreshService = Objects.requireNonNull(tokenRefreshService, "tokenRefreshService");
    }

    /**
     * 현재 연결의 bot 정보를 조회하고 첫 401에 한해 최신 token으로 한 번만 재시도한다.
     * 두 번째 401은 추가 refresh를 막기 위해 재인증 필요 상태로만 변환한다.
     */
    public NotionBotUser retrieveCurrentBot(Long serviceWorkspaceId) {
        NotionAccessTokenSnapshot firstSnapshot = accessTokenService.load(serviceWorkspaceId);
        try {
            return apiClient.retrieveCurrentBot(firstSnapshot.accessToken());
        } catch (NotionApiException exception) {
            if (exception.failure() != NotionApiFailure.UNAUTHORIZED) {
                throw exception;
            }
        }

        NotionTokenRefreshOutcome refreshOutcome = tokenRefreshService.refreshIfUnchanged(
                serviceWorkspaceId,
                firstSnapshot.accessTokenCiphertext()
        );
        if (refreshOutcome == NotionTokenRefreshOutcome.REAUTH_REQUIRED) {
            throw new NotionConnectionUnavailableException();
        }
        if (refreshOutcome != NotionTokenRefreshOutcome.REFRESHED
                && refreshOutcome != NotionTokenRefreshOutcome.ALREADY_REFRESHED) {
            throw new NotionConnectionUnavailableException();
        }

        NotionAccessTokenSnapshot latestSnapshot = accessTokenService.load(serviceWorkspaceId);
        try {
            return apiClient.retrieveCurrentBot(latestSnapshot.accessToken());
        } catch (NotionApiException exception) {
            if (exception.failure() == NotionApiFailure.UNAUTHORIZED) {
                throw new NotionConnectionUnavailableException();
            }
            throw exception;
        }
    }
    /** 페이지 검색도 최초 401에만 token을 갱신하고 최신 snapshot으로 한 번만 재시도한다. */
    public NotionPageSearchResult searchPages(Long serviceWorkspaceId, String query, String cursor, int pageSize) {
        return executeWithSingleRefresh(
                serviceWorkspaceId,
                accessToken -> apiClient.searchPages(accessToken, query, cursor, pageSize)
        );
    }


    /** 페이지 조회도 bot 조회와 같은 401 갱신 경계를 사용해 연결 복구 정책을 일관되게 유지한다. */
    public NotionPageSummary retrievePage(Long serviceWorkspaceId, String pageId) {
        return executeWithSingleRefresh(serviceWorkspaceId, accessToken -> apiClient.retrievePage(accessToken, pageId));
    }

    /** 첫 401에서만 refresh하고 재시도 401은 재인증 필요 상태로 바꾸는 공통 실행 경계다. */
    private <T> T executeWithSingleRefresh(Long serviceWorkspaceId, java.util.function.Function<String, T> request) {
        NotionAccessTokenSnapshot firstSnapshot = accessTokenService.load(serviceWorkspaceId);
        try {
            return request.apply(firstSnapshot.accessToken());
        } catch (NotionApiException exception) {
            if (exception.failure() != NotionApiFailure.UNAUTHORIZED) {
                throw exception;
            }
        }

        NotionTokenRefreshOutcome refreshOutcome = tokenRefreshService.refreshIfUnchanged(
                serviceWorkspaceId,
                firstSnapshot.accessTokenCiphertext()
        );
        if (refreshOutcome != NotionTokenRefreshOutcome.REFRESHED
                && refreshOutcome != NotionTokenRefreshOutcome.ALREADY_REFRESHED) {
            throw new NotionConnectionUnavailableException();
        }

        NotionAccessTokenSnapshot latestSnapshot = accessTokenService.load(serviceWorkspaceId);
        try {
            return request.apply(latestSnapshot.accessToken());
        } catch (NotionApiException exception) {
            if (exception.failure() == NotionApiFailure.UNAUTHORIZED) {
                throw new NotionConnectionUnavailableException();
            }
            throw exception;
        }
    }
}
