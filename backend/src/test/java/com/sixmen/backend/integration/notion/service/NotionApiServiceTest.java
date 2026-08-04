package com.sixmen.backend.integration.notion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.client.NotionApiClient;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionBotUser;
import com.sixmen.backend.integration.notion.client.NotionDatabaseResource;
import com.sixmen.backend.integration.notion.client.NotionCreatedPage;
import com.sixmen.backend.integration.notion.client.NotionPageSearchResult;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshException;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshFailure;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Notion API 401을 한 번만 갱신·재시도하는 Service의 처리 경계를 검증한다. */
@ExtendWith(MockitoExtension.class)
class NotionApiServiceTest {

    private static final long SERVICE_USER_ID = 7L;
    private static final NotionAccessTokenSnapshot FIRST_SNAPSHOT =
            new NotionAccessTokenSnapshot("first-access-token", "first-access-ciphertext");
    private static final NotionAccessTokenSnapshot LATEST_SNAPSHOT =
            new NotionAccessTokenSnapshot("latest-access-token", "latest-access-ciphertext");

    @Mock private NotionAccessTokenService accessTokenService;
    @Mock private NotionApiClient apiClient;
    @Mock private NotionTokenRefreshService tokenRefreshService;
    @Mock private NotionRetrySleeper retrySleeper;
    private NotionApiService service;

    /** 각 시나리오가 token 조회, provider 호출, refresh 경계를 독립적으로 검증하도록 Service를 조립한다. */
    @BeforeEach
    void setUp() {
        service = new NotionApiService(accessTokenService, apiClient, tokenRefreshService, retrySleeper);
    }

    /** 첫 provider 호출이 성공하면 snapshot을 한 번만 읽고 refresh 없이 결과를 반환해야 한다. */
    @Test
    void returnsFirstCallResultWithoutRefresh() {
        NotionBotUser expected = botUser("bot-id");
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT);
        when(apiClient.retrieveCurrentBot("first-access-token")).thenReturn(expected);

        assertThat(service.retrieveCurrentBot(SERVICE_USER_ID)).isSameAs(expected);

        verify(accessTokenService).load(SERVICE_USER_ID);
        verify(apiClient).retrieveCurrentBot("first-access-token");
        verifyNoInteractions(tokenRefreshService);
    }

    /** 첫 호출의 401 이외 provider 실패는 refresh 정책과 무관하므로 원본 예외를 그대로 전달해야 한다. */
    @Test
    void propagatesNonUnauthorizedFailureWithoutRefresh() {
        NotionApiException failure = new NotionApiException(NotionApiFailure.FORBIDDEN);
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT);
        when(apiClient.retrieveCurrentBot("first-access-token")).thenThrow(failure);

        assertThatThrownBy(() -> service.retrieveCurrentBot(SERVICE_USER_ID)).isSameAs(failure);

        verify(accessTokenService).load(SERVICE_USER_ID);
        verify(apiClient).retrieveCurrentBot("first-access-token");
        verifyNoInteractions(tokenRefreshService);
    }

    /** 첫 401 뒤 refresh가 끝나면 최신 snapshot을 다시 읽어 원 요청을 정확히 한 번 재시도해야 한다. */
    @Test
    void retriesOnceWithLatestSnapshotAfterRefresh() {
        NotionBotUser expected = botUser("latest-bot-id");
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT, LATEST_SNAPSHOT);
        when(apiClient.retrieveCurrentBot("first-access-token"))
                .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
        when(tokenRefreshService.refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext"))
                .thenReturn(NotionTokenRefreshOutcome.REFRESHED);
        when(apiClient.retrieveCurrentBot("latest-access-token")).thenReturn(expected);

        assertThat(service.retrieveCurrentBot(SERVICE_USER_ID)).isSameAs(expected);

        verify(accessTokenService, times(2)).load(SERVICE_USER_ID);
        verify(tokenRefreshService).refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext");
        verify(apiClient).retrieveCurrentBot("first-access-token");
        verify(apiClient).retrieveCurrentBot("latest-access-token");
    }

    /** 페이지 검색도 bot 조회와 같은 401 단 한 번 갱신 경계를 통해 최신 token으로 재시도해야 한다. */
    @Test
    void searchPages_retriesOnceWithLatestSnapshotAfterRefresh() {
        NotionPageSearchResult expected = new NotionPageSearchResult(java.util.List.of(), "next-cursor");
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT, LATEST_SNAPSHOT);
        when(apiClient.searchPages("first-access-token", "roadmap", "cursor-1", 20))
                .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
        when(tokenRefreshService.refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext"))
                .thenReturn(NotionTokenRefreshOutcome.REFRESHED);
        when(apiClient.searchPages("latest-access-token", "roadmap", "cursor-1", 20)).thenReturn(expected);

        assertThat(service.searchPages(SERVICE_USER_ID, "roadmap", "cursor-1", 20)).isSameAs(expected);

        verify(accessTokenService, times(2)).load(SERVICE_USER_ID);
        verify(tokenRefreshService).refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext");
        verify(apiClient).searchPages("first-access-token", "roadmap", "cursor-1", 20);
        verify(apiClient).searchPages("latest-access-token", "roadmap", "cursor-1", 20);
    }

    /** 페이지 조회도 갱신 후 재시도 결과를 반환해 리소스 종류에 따른 401 정책 차이를 만들지 않아야 한다. */
    @Test
    void retrievePage_retriesOnceWithLatestSnapshotAfterRefresh() {
        NotionPageSummary expected = new NotionPageSummary(
                "page-id", "Roadmap", "https://www.notion.so/page-id", null, "2026-07-28T01:02:03.000Z");
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT, LATEST_SNAPSHOT);
        when(apiClient.retrievePage("first-access-token", "page-id"))
                .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
        when(tokenRefreshService.refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext"))
                .thenReturn(NotionTokenRefreshOutcome.ALREADY_REFRESHED);
        when(apiClient.retrievePage("latest-access-token", "page-id")).thenReturn(expected);

        assertThat(service.retrievePage(SERVICE_USER_ID, "page-id")).isSameAs(expected);

        verify(accessTokenService, times(2)).load(SERVICE_USER_ID);
        verify(tokenRefreshService).refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext");
        verify(apiClient).retrievePage("first-access-token", "page-id");
        verify(apiClient).retrievePage("latest-access-token", "page-id");
    }

    /** 정상 token에서는 Markdown 원문을 한 번만 조회하고 refresh 경계를 호출하지 않는다. */
    @Test
    void retrievePageMarkdown_usesWorkspaceTokenAndPreservesMarkdown() {
        String markdown = "\n# Raw\n  ";
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT);
        when(apiClient.retrievePageMarkdown("first-access-token", "page-id")).thenReturn(markdown);

        assertThat(service.retrievePageMarkdown(SERVICE_USER_ID, "page-id")).isEqualTo(markdown);

        verify(apiClient, times(1)).retrievePageMarkdown("first-access-token", "page-id");
        verifyNoInteractions(tokenRefreshService);
    }

    /** Markdown 조회의 첫 401도 공통 recovery 경계에서 최신 token으로 정확히 한 번 재시도한다. */
    @Test
    void retrievePageMarkdown_retriesOnceWithLatestTokenAfter401() {
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT, LATEST_SNAPSHOT);
        when(apiClient.retrievePageMarkdown("first-access-token", "page-id"))
                .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
        when(tokenRefreshService.refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext"))
                .thenReturn(NotionTokenRefreshOutcome.REFRESHED);
        when(apiClient.retrievePageMarkdown("latest-access-token", "page-id")).thenReturn("# latest");

        assertThat(service.retrievePageMarkdown(SERVICE_USER_ID, "page-id")).isEqualTo("# latest");

        verify(apiClient).retrievePageMarkdown("first-access-token", "page-id");
        verify(apiClient).retrievePageMarkdown("latest-access-token", "page-id");
    }

    /** 다른 요청이 갱신한 경우에도 최신 snapshot을 읽어 한 번만 재시도해야 한다. */
    @Test
    void retriesOnceWithLatestSnapshotWhenAlreadyRefreshed() {
        NotionBotUser expected = botUser("latest-bot-id");
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT, LATEST_SNAPSHOT);
        when(apiClient.retrieveCurrentBot("first-access-token"))
                .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
        when(tokenRefreshService.refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext"))
                .thenReturn(NotionTokenRefreshOutcome.ALREADY_REFRESHED);
        when(apiClient.retrieveCurrentBot("latest-access-token")).thenReturn(expected);

        assertThat(service.retrieveCurrentBot(SERVICE_USER_ID)).isSameAs(expected);

        verify(accessTokenService, times(2)).load(SERVICE_USER_ID);
        verify(tokenRefreshService).refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext");
        verify(apiClient).retrieveCurrentBot("latest-access-token");
    }

    /** refresh 결과가 재인증 필요면 최신 token을 다시 읽거나 provider를 재호출하지 않아야 한다. */
    @Test
    void rejectsConnectionWithoutRetryWhenRefreshRequiresReauthentication() {
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT);
        when(apiClient.retrieveCurrentBot("first-access-token"))
                .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
        when(tokenRefreshService.refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext"))
                .thenReturn(NotionTokenRefreshOutcome.REAUTH_REQUIRED);

        assertThatThrownBy(() -> service.retrieveCurrentBot(SERVICE_USER_ID))
                .isInstanceOf(NotionConnectionUnavailableException.class);

        verify(accessTokenService).load(SERVICE_USER_ID);
        verify(tokenRefreshService).refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext");
        verify(apiClient).retrieveCurrentBot("first-access-token");
        verify(apiClient, never()).retrieveCurrentBot("latest-access-token");
    }

    /** refresh의 일시 실패는 재인증으로 오분류하지 않고 호출자에게 동일 예외로 전달해야 한다. */
    @Test
    void propagatesTemporaryRefreshFailure() {
        NotionTokenRefreshException failure = new NotionTokenRefreshException(
                NotionTokenRefreshFailure.PROVIDER_UNAVAILABLE);
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT);
        when(apiClient.retrieveCurrentBot("first-access-token"))
                .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
        when(tokenRefreshService.refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext"))
                .thenThrow(failure);

        assertThatThrownBy(() -> service.retrieveCurrentBot(SERVICE_USER_ID)).isSameAs(failure);

        verify(accessTokenService).load(SERVICE_USER_ID);
        verify(apiClient).retrieveCurrentBot("first-access-token");
        verify(tokenRefreshService).refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext");
    }

    /** 재시도도 401이면 두 번째 refresh나 세 번째 API 호출 없이 재인증 필요로 종료해야 한다. */
    @Test
    void rejectsConnectionAfterSecondUnauthorizedWithoutAnotherRefresh() {
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT, LATEST_SNAPSHOT);
        when(apiClient.retrieveCurrentBot("first-access-token"))
                .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
        when(tokenRefreshService.refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext"))
                .thenReturn(NotionTokenRefreshOutcome.REFRESHED);
        when(apiClient.retrieveCurrentBot("latest-access-token"))
                .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));

        assertThatThrownBy(() -> service.retrieveCurrentBot(SERVICE_USER_ID))
                .isInstanceOf(NotionConnectionUnavailableException.class);

        verify(accessTokenService, times(2)).load(SERVICE_USER_ID);
        verify(apiClient).retrieveCurrentBot("first-access-token");
        verify(apiClient).retrieveCurrentBot("latest-access-token");
        verify(tokenRefreshService, times(1))
                .refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext");
    }

    /** Database 생성도 401 뒤에는 최신 token으로 한 번만 복구한다. */
    @Test
    void createDatabase_retriesOnceWithLatestTokenAfter401() {
        NotionDatabaseResource expected = new NotionDatabaseResource("database-id", null, List.of());
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT, LATEST_SNAPSHOT);
        when(apiClient.createDatabase("first-access-token", "parent-page-id", NotionDatabasePurpose.MEETING))
                .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
        when(tokenRefreshService.refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext"))
                .thenReturn(NotionTokenRefreshOutcome.REFRESHED);
        when(apiClient.createDatabase("latest-access-token", "parent-page-id", NotionDatabasePurpose.MEETING))
                .thenReturn(expected);

        assertThat(service.createDatabase(SERVICE_USER_ID, "parent-page-id", NotionDatabasePurpose.MEETING)).isSameAs(expected);

        verify(apiClient).createDatabase("first-access-token", "parent-page-id", NotionDatabasePurpose.MEETING);
        verify(apiClient).createDatabase("latest-access-token", "parent-page-id", NotionDatabasePurpose.MEETING);
        verify(tokenRefreshService).refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext");
    }

    /** Rate limit 응답은 Retry-After만큼 대기한 뒤 한 번만 같은 token으로 재시도한다. */
    @Test
    void createDatabase_waitsRetryAfterAndRetriesRateLimitOnce() {
        NotionDatabaseResource expected = new NotionDatabaseResource("database-id", null, List.of());
        NotionApiException rateLimited = new NotionApiException(
                NotionApiFailure.RATE_LIMITED, Duration.ofSeconds(2));
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT);
        when(apiClient.createDatabase("first-access-token", "parent-page-id", NotionDatabasePurpose.MEETING))
                .thenThrow(rateLimited)
                .thenReturn(expected);

        assertThat(service.createDatabase(SERVICE_USER_ID, "parent-page-id", NotionDatabasePurpose.MEETING)).isSameAs(expected);

        verify(retrySleeper).sleep(Duration.ofSeconds(2));
        verify(apiClient, times(2)).createDatabase("first-access-token", "parent-page-id", NotionDatabasePurpose.MEETING);
        verifyNoInteractions(tokenRefreshService);
    }

    /** 두 번째 rate limit은 추가 대기나 세 번째 provider 호출 없이 원래 예외로 전파한다. */
    @Test
    void createDatabase_propagatesSecondRateLimitWithoutThirdCall() {
        NotionApiException firstRateLimit = new NotionApiException(
                NotionApiFailure.RATE_LIMITED, Duration.ofSeconds(2));
        NotionApiException secondRateLimit = new NotionApiException(NotionApiFailure.RATE_LIMITED);
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT);
        when(apiClient.createDatabase("first-access-token", "parent-page-id", NotionDatabasePurpose.MEETING))
                .thenThrow(firstRateLimit)
                .thenThrow(secondRateLimit);

        assertThatThrownBy(() -> service.createDatabase(SERVICE_USER_ID, "parent-page-id", NotionDatabasePurpose.MEETING))
                .isSameAs(secondRateLimit);

        verify(retrySleeper).sleep(Duration.ofSeconds(2));
        verify(apiClient, times(2)).createDatabase("first-access-token", "parent-page-id", NotionDatabasePurpose.MEETING);
        verifyNoInteractions(tokenRefreshService);
    }

    /** Page 생성도 공통 recovery 경계에서 workspace token을 읽고 Markdown 원문을 위임한다. */
    @Test
    void createPage_usesWorkspaceTokenAndPreservesMarkdown() {
        NotionCreatedPage expected = new NotionCreatedPage("page-1", "https://www.notion.so/page-1");
        when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT);
        when(apiClient.createPage("first-access-token", "ds-1", "회의명", "회의록", "# 본문"))
                .thenReturn(expected);

        assertThat(service.createPage(SERVICE_USER_ID, "ds-1", "회의명", "회의록", "# 본문")).isSameAs(expected);

        verify(accessTokenService).load(SERVICE_USER_ID);
        verify(apiClient).createPage("first-access-token", "ds-1", "회의명", "회의록", "# 본문");
    }

    /** 테스트가 token을 보유하지 않는 안전한 bot 응답만 만들도록 provider 불변식을 채운다. */
    private NotionBotUser botUser(String id) {
        return new NotionBotUser(id, "user", "bot", null, null, null, null);
    }
}
