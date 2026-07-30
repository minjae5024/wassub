package com.sixmen.backend.integration.jira.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.jira.cache.FakeCacheStore;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import com.sixmen.backend.integration.jira.service.JiraAccessContext;
import com.sixmen.backend.integration.jira.service.JiraRateLimitGuard;
import com.sixmen.backend.integration.jira.service.JiraWorkspaceConnectionService;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * 429 백오프가 <b>실제로 호출을 줄이는지</b> 확인한다.
 *
 * <p>429를 예외로 번역하는 것만으로는 부족하다. 그것만 하면 다음 요청이 그대로 또 나가서
 * 제한이 풀리지 않는다. 여기서는 "두 번째 호출이 Jira까지 가지 않는다"를 고정한다.
 */
class JiraApiClientRateLimitTest {

    private static final Long USER_ID = 1L;
    private static final String API_BASE = "https://api.atlassian.com";
    private static final JiraAccessContext CONTEXT =
            new JiraAccessContext("access-1", "cloud-1", "https://example.atlassian.net");

    /** 보드 목록 빈 응답. record가 primitive 필드를 가져 최소 JSON으로는 매핑되지 않는다. */
    private static final String EMPTY_BOARDS = """
            { "startAt": 0, "maxResults": 50, "total": 0, "isLast": true, "values": [] }
            """;

    private MockRestServiceServer server;
    private JiraWorkspaceConnectionService tokenService;
    private FakeCacheStore cacheStore;
    private JiraApiClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(API_BASE);
        server = MockRestServiceServer.bindTo(builder).build();

        tokenService = mock(JiraWorkspaceConnectionService.class);
        when(tokenService.accessContext(anyLong())).thenReturn(CONTEXT);

        cacheStore = new FakeCacheStore();
        client = new JiraApiClient(builder.build(), tokenService, new JiraRateLimitGuard(cacheStore));
    }

    @Test
    @DisplayName("★ 429를 받으면 다음 호출은 Jira까지 나가지 않는다 (연사 억제)")
    void secondCallDoesNotReachJiraAfterRateLimit() {
        server.expect(anything())
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "30"));

        assertThatThrownBy(() -> client.boards(USER_ID))
                .isInstanceOf(JiraApiException.class)
                .satisfies(e -> assertThat(((JiraApiException) e).getStatus())
                        .isEqualTo(HttpStatus.TOO_MANY_REQUESTS));

        // 두 번째 호출도 429지만, 이번엔 Jira에 나가지 않고 즉시 끊긴다.
        assertThatThrownBy(() -> client.boards(USER_ID))
                .isInstanceOf(JiraApiException.class);

        // 요청은 1건만 나갔다. 2건이 나갔다면 여기서 "No further requests expected"로 실패한다.
        server.verify();
        // 보류 중에는 토큰 해석조차 하지 않는다.
        verify(tokenService, times(1)).accessContext(USER_ID);
    }

    @Test
    @DisplayName("보류가 풀리면 다시 호출된다")
    void resumesAfterHoldExpires() {
        server.expect(anything())
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "30"));

        assertThatThrownBy(() -> client.boards(USER_ID)).isInstanceOf(JiraApiException.class);

        cacheStore.advance(Duration.ofSeconds(31));

        server.reset();
        server.expect(anything())
                .andRespond(withSuccess(EMPTY_BOARDS, MediaType.APPLICATION_JSON));

        assertThat(client.boards(USER_ID)).isNotNull();
        server.verify();
    }

    @Test
    @DisplayName("다른 사용자는 한 사용자의 429에 막히지 않는다")
    void otherUserIsNotBlocked() {
        server.expect(anything())
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "30"));

        assertThatThrownBy(() -> client.boards(USER_ID)).isInstanceOf(JiraApiException.class);

        server.reset();
        server.expect(anything())
                .andRespond(withSuccess(EMPTY_BOARDS, MediaType.APPLICATION_JSON));

        assertThat(client.boards(2L)).isNotNull();
        server.verify();
    }

    @Test
    @DisplayName("429가 아닌 오류는 보류를 걸지 않는다 (403은 재시도해도 같으므로 별개다)")
    void doesNotHoldOnNonRateLimitError() {
        server.expect(anything())
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> client.boards(USER_ID)).isInstanceOf(JiraApiException.class);

        server.reset();
        server.expect(anything())
                .andRespond(withSuccess(EMPTY_BOARDS, MediaType.APPLICATION_JSON));

        // 보류가 걸리지 않았으므로 다음 호출은 정상적으로 Jira까지 나간다.
        assertThat(client.boards(USER_ID)).isNotNull();
        server.verify();
        verify(tokenService, never()).forceRefresh(anyLong());
    }
}
