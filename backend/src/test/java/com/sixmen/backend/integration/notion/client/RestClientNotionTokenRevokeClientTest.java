package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.SocketTimeoutException;
import java.net.URI;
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

/** Mock HTTP 서버로 revoke 요청 형식과 민감정보 없는 실패 변환을 검증한다. */
class RestClientNotionTokenRevokeClientTest {

    private static final String ACCESS_TOKEN = "access-token-secret";
    private static final String PROVIDER_BODY = "provider-detail";

    private MockRestServiceServer server;
    private RestClientNotionTokenRevokeClient client;

    /** 실제 네트워크 없이 RestClient가 만든 요청 전체를 관찰한다. */
    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new RestClientNotionTokenRevokeClient(builder.build(), properties());
    }

    /** Notion revoke 제약에 맞춰 Basic 인증, 버전, JSON token body로 POST한다. */
    @Test
    void sendsRevokeRequest() {
        server.expect(requestTo(properties().revokeUri()))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, expectedBasicAuthorization()))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(header("Notion-Version", "2026-03-11"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"token\":\"" + ACCESS_TOKEN + "\"}"))
                .andRespond(withSuccess("{\"request_id\":\"550e8400-e29b-41d4-a716-446655440000\"}",
                        MediaType.APPLICATION_JSON));

        client.revoke(ACCESS_TOKEN);

        server.verify();
    }

    /** 200 이외의 상태는 provider body를 보존하지 않고 호출자가 처리할 분류로 바꾼다. */
    @ParameterizedTest
    @MethodSource("httpFailures")
    void mapsHttpFailuresWithoutSensitiveValues(HttpStatus status, NotionTokenRevokeFailure expectedFailure) {
        server.expect(requestTo(properties().revokeUri()))
                .andRespond(withStatus(status).body(ACCESS_TOKEN + " " + PROVIDER_BODY));

        assertThatThrownBy(() -> client.revoke(ACCESS_TOKEN))
                .isInstanceOfSatisfying(NotionTokenRevokeException.class, exception -> {
                    assertThat(exception.failure()).isEqualTo(expectedFailure);
                    assertThat(exception.getMessage()).doesNotContain(ACCESS_TOKEN, PROVIDER_BODY, "client-secret");
                    assertThat(exception.toString()).doesNotContain(ACCESS_TOKEN, PROVIDER_BODY, "client-secret");
                });
    }

    /**
     * revoke의 400은 이미 폐기된 token이라는 뜻으로 단정할 수 없다. validation_error 등은
     * 요청 또는 provider 계약 문제일 수 있으므로 로컬 연결을 보존할 수 있게 보수적으로 분류한다.
     */
    @ParameterizedTest
    @MethodSource("badRequestBodies")
    void preservesLocalConnectionForAmbiguousBadRequestResponses(String providerBody) {
        server.expect(requestTo(properties().revokeUri()))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body(providerBody));

        assertThatThrownBy(() -> client.revoke(ACCESS_TOKEN))
                .isInstanceOfSatisfying(NotionTokenRevokeException.class, exception -> {
                    assertThat(exception.failure()).isEqualTo(NotionTokenRevokeFailure.UNKNOWN_PROVIDER_ERROR);
                    assertThat(exception.getMessage()).doesNotContain(providerBody, ACCESS_TOKEN);
                });
    }

    /**
     * revoke 성공도 Notion이 요청을 처리했다는 식별자가 있어야만 신뢰한다. 빈 본문이나 형식 오류를
     * 성공으로 취급하면 provider 응답 계약이 깨졌을 때 연결을 잘못 삭제할 수 있다.
     */
    @ParameterizedTest
    @MethodSource("invalidSuccessBodies")
    void rejectsInvalidSuccessResponseWithoutSensitiveValues(String responseBody) {
        server.expect(requestTo(properties().revokeUri()))
                .andRespond(withSuccess(responseBody, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.revoke(ACCESS_TOKEN))
                .isInstanceOfSatisfying(NotionTokenRevokeException.class, exception -> {
                    assertThat(exception.failure()).isEqualTo(NotionTokenRevokeFailure.INVALID_RESPONSE);
                    assertThat(exception.getMessage()).doesNotContain(ACCESS_TOKEN, "client-secret");
                    if (!responseBody.isBlank()) {
                        assertThat(exception.getMessage()).doesNotContain(responseBody);
                    }
                });
    }

    /**
     * revoke 계약은 단순한 2xx가 아니라 정확히 200만 성공이다. 비동기 수락이나 생성 응답을 성공으로
     * 처리하면 실제 폐기 완료를 보장하지 못한 채 로컬 연결을 삭제할 수 있다.
     */
    @ParameterizedTest
    @MethodSource("nonOkSuccessStatuses")
    void rejectsNonOkResponseEvenWhenRequestIdIsValid(HttpStatus status) {
        server.expect(requestTo(properties().revokeUri()))
                .andRespond(withStatus(status)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"request_id\":\"550e8400-e29b-41d4-a716-446655440000\"}"));

        assertThatThrownBy(() -> client.revoke(ACCESS_TOKEN))
                .isInstanceOfSatisfying(NotionTokenRevokeException.class,
                        exception -> assertThat(exception.failure())
                                .isEqualTo(NotionTokenRevokeFailure.INVALID_RESPONSE));
    }

    /** 네트워크 원인과 provider detail은 token 노출을 막기 위해 보존하지 않는다. */
    @Test
    void mapsNetworkFailureWithoutAccessToken() {
        server.expect(requestTo(properties().revokeUri()))
                .andRespond(withException(new SocketTimeoutException(ACCESS_TOKEN)));

        assertThatThrownBy(() -> client.revoke(ACCESS_TOKEN))
                .isInstanceOfSatisfying(NotionTokenRevokeException.class, exception -> {
                    assertThat(exception.failure()).isEqualTo(NotionTokenRevokeFailure.NETWORK_ERROR);
                    assertThat(exception.getMessage()).doesNotContain(ACCESS_TOKEN);
                    assertThat(exception.toString()).doesNotContain(ACCESS_TOKEN);
                    assertThat(stackTraceOf(exception)).doesNotContain(ACCESS_TOKEN);
                });
    }

    /** API 계약의 상태별 오류 처리를 서비스 계층에 필요한 의미로 고정한다. */
    private static Stream<Arguments> httpFailures() {
        return Stream.of(
                Arguments.of(HttpStatus.BAD_REQUEST, NotionTokenRevokeFailure.UNKNOWN_PROVIDER_ERROR),
                Arguments.of(HttpStatus.UNAUTHORIZED, NotionTokenRevokeFailure.CLIENT_AUTHENTICATION_FAILED),
                Arguments.of(HttpStatus.FORBIDDEN, NotionTokenRevokeFailure.CLIENT_AUTHENTICATION_FAILED),
                Arguments.of(HttpStatus.TOO_MANY_REQUESTS, NotionTokenRevokeFailure.RATE_LIMITED),
                Arguments.of(HttpStatus.INTERNAL_SERVER_ERROR, NotionTokenRevokeFailure.PROVIDER_UNAVAILABLE),
                Arguments.of(HttpStatus.NOT_FOUND, NotionTokenRevokeFailure.UNKNOWN_PROVIDER_ERROR));
    }

    /** provider body는 분류 근거로 읽지 않으며, 다양한 400 원문이 로컬 삭제로 이어지지 않음을 검증한다. */
    private static Stream<String> badRequestBodies() {
        return Stream.of(
                "{\"code\":\"invalid_json\"}",
                "{\"code\":\"missing_version\"}",
                "{\"code\":\"validation_error\"}"
        );
    }

    /** request_id 누락·공백·비표준 UUID와 JSON 파싱 실패는 모두 신뢰할 수 없는 성공 응답이다. */
    private static Stream<String> invalidSuccessBodies() {
        return Stream.of(
                "",
                "not-json",
                "{}",
                "{\"request_id\":null}",
                "{\"request_id\":\"   \"}",
                "{\"request_id\":\"not-a-uuid\"}"
        );
    }

    /** provider가 처리 완료를 보장하지 않는 201·202도 유효한 request_id만으로는 성공이 될 수 없다. */
    private static Stream<HttpStatus> nonOkSuccessStatuses() {
        return Stream.of(HttpStatus.CREATED, HttpStatus.ACCEPTED);
    }

    /** HTTP Basic 인증값을 직접 계산해 credential 조합이 바뀌지 않도록 검증한다. */
    private String expectedBasicAuthorization() {
        return "Basic " + Base64.getEncoder().encodeToString(
                "client-id:client-secret".getBytes(StandardCharsets.UTF_8));
    }

    /** HTTPS revoke URI 검증을 통과하는 유효 OAuth 설정 fixture를 만든다. */
    private NotionOAuthProperties properties() {
        return new NotionOAuthProperties(
                "client-id",
                "client-secret",
                URI.create("http://localhost:8080/api/v1/notion/oauth/callback"),
                URI.create("https://api.notion.com/v1/oauth/authorize"),
                URI.create("https://api.notion.com/v1/oauth/token"),
                URI.create("https://api.notion.com/v1/oauth/revoke"),
                "2026-03-11",
                "cookie-key",
                Duration.ofMinutes(5),
                URI.create("http://localhost:3000"),
                true,
                Set.of("/notion/complete")
        );
    }

    /** 예외 로그 출력에도 access token이 없음을 검증하려고 stack trace 문자열을 만든다. */
    private String stackTraceOf(Throwable exception) {
        StringWriter output = new StringWriter();
        exception.printStackTrace(new PrintWriter(output));
        return output.toString();
    }
}
