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
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshException;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshFailure;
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
    private NotionApiService service;

    /** 각 시나리오가 token 조회, provider 호출, refresh 경계를 독립적으로 검증하도록 Service를 조립한다. */
    @BeforeEach
    void setUp() {
        service = new NotionApiService(accessTokenService, apiClient, tokenRefreshService);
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

    /** 테스트가 token을 보유하지 않는 안전한 bot 응답만 만들도록 provider 불변식을 채운다. */
    private NotionBotUser botUser(String id) {
        return new NotionBotUser(id, "user", "bot", null, null, null, null);
    }
}
