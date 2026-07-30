package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;

import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.net.URI;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Mock HTTP 서버로 refresh grant 요청, 응답 변환과 안전한 실패 매핑을 검증한다. */
class RestClientNotionTokenRefreshClientTest {

    private MockRestServiceServer server;
    private RestClientNotionTokenRefreshClient client;

    /** 실제 네트워크 없이 RestClient 요청 전체를 관찰할 Mock 서버를 연결한다. */
    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new RestClientNotionTokenRefreshClient(builder.build(), properties());
    }

    /** refresh token은 Basic 인증과 필수 header가 설정된 JSON body로만 전달해야 한다. */
    @Test
    void sendsRefreshGrantAndMapsRotatedTokens() {
        server.expect(requestTo(properties().tokenUri()))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, expectedBasicAuthorization()))
                .andExpect(header("Notion-Version", "2026-03-11"))
                .andExpect(content().json("""
                        {"grant_type":"refresh_token","refresh_token":"refresh-secret"}
                        """))
                .andRespond(withSuccess("""
                        {"access_token":"new-access","token_type":"bearer","refresh_token":"new-refresh"}
                        """, MediaType.APPLICATION_JSON));

        NotionTokenRefreshResult result = client.refresh("refresh-secret");

        assertThat(result.accessToken()).isEqualTo("new-access");
        assertThat(result.refreshToken()).isEqualTo("new-refresh");
        server.verify();
    }

    /** 인증 거부 응답은 provider body나 refresh token을 노출하지 않고 재인증 분류로 변환해야 한다. */
    @Test
    void mapsAuthenticationFailureWithoutSensitiveValues() {
        server.expect(requestTo(properties().tokenUri()))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("refresh-secret provider-detail"));

        assertThatThrownBy(() -> client.refresh("refresh-secret"))
                .isInstanceOfSatisfying(NotionTokenRefreshException.class, exception -> {
                    assertThat(exception.failure()).isEqualTo(NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED);
                    assertThat(exception.getMessage()).doesNotContain("refresh-secret", "provider-detail");
                });
    }

    /** Notion이 refresh token을 회전하지 않으면 기존 암호문을 유지할 수 있도록 null을 정상 결과로 전달한다. */
    @Test
    void mapsResponseWithoutRotatedRefreshToken() {
        server.expect(requestTo(properties().tokenUri()))
                .andRespond(withSuccess("""
                        {"access_token":"new-access","token_type":"bearer"}
                        """, MediaType.APPLICATION_JSON));

        NotionTokenRefreshResult result = client.refresh("refresh-secret");

        assertThat(result.hasRotatedRefreshToken()).isFalse();
    }

    /** HTTP 상태는 재인증 필요 여부와 재시도 가능성을 구분하는 내부 실패 유형으로만 변환한다. */
    @ParameterizedTest
    @MethodSource("httpFailures")
    void mapsHttpFailures(HttpStatus status, NotionTokenRefreshFailure expectedFailure) {
        server.expect(requestTo(properties().tokenUri())).andRespond(withStatus(status));

        assertThatThrownBy(() -> client.refresh("refresh-secret"))
                .isInstanceOfSatisfying(NotionTokenRefreshException.class,
                        exception -> assertThat(exception.failure()).isEqualTo(expectedFailure));
    }

    /** 연결과 읽기 제한 시간을 넘긴 호출은 provider 응답 오류와 구분해 네트워크 실패로 반환한다. */
    @Test
    void mapsNetworkFailure() {
        server.expect(requestTo(properties().tokenUri()))
                .andRespond(withException(new SocketTimeoutException("refresh-secret")));

        assertThatThrownBy(() -> client.refresh("refresh-secret"))
                .isInstanceOfSatisfying(NotionTokenRefreshException.class, exception -> {
                    assertThat(exception.failure()).isEqualTo(NotionTokenRefreshFailure.NETWORK_ERROR);
                    assertThat(exception.getMessage()).doesNotContain("refresh-secret");
                });
    }

    /** 2xx라도 필수 token 필드가 없으면 저장하지 않고 잘못된 provider 응답으로 거부한다. */
    @Test
    void rejectsMalformedSuccessResponse() {
        server.expect(requestTo(properties().tokenUri()))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.refresh("refresh-secret"))
                .isInstanceOfSatisfying(NotionTokenRefreshException.class,
                        exception -> assertThat(exception.failure())
                                .isEqualTo(NotionTokenRefreshFailure.INVALID_RESPONSE));
    }

    private static Stream<Arguments> httpFailures() {
        return Stream.of(
                Arguments.of(HttpStatus.BAD_REQUEST, NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED),
                Arguments.of(HttpStatus.UNAUTHORIZED, NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED),
                Arguments.of(HttpStatus.FORBIDDEN, NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED),
                Arguments.of(HttpStatus.TOO_MANY_REQUESTS, NotionTokenRefreshFailure.RATE_LIMITED),
                Arguments.of(HttpStatus.INTERNAL_SERVER_ERROR, NotionTokenRefreshFailure.PROVIDER_UNAVAILABLE),
                Arguments.of(HttpStatus.NOT_FOUND, NotionTokenRefreshFailure.UNKNOWN_PROVIDER_ERROR));
    }

    /** 테스트 자격 증명으로 예상 Basic header를 계산한다. */
    private String expectedBasicAuthorization() {
        return "Basic " + Base64.getEncoder().encodeToString(
                "client-id:client-secret".getBytes(StandardCharsets.UTF_8));
    }

    /** Client 요청에 필요한 검증 완료 OAuth 설정을 만든다. */
    private NotionOAuthProperties properties() {
        return new NotionOAuthProperties("client-id", "client-secret",
                URI.create("http://localhost:8080/api/notion/oauth/callback"),
                URI.create("https://api.notion.com/v1/oauth/authorize"),
                URI.create("https://api.notion.com/v1/oauth/token"), URI.create("https://api.notion.com/v1/oauth/revoke"),
                "2026-03-11", "cookie-key",
                Duration.ofMinutes(5), URI.create("http://localhost:3000"), true,
                Set.of("/notion/complete"));
    }
}
