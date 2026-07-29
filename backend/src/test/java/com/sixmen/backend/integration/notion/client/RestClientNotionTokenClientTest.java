package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.io.IOException;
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

/** Mock HTTP 서버로 Notion token 요청 형식, 응답 변환과 안전한 오류 매핑을 검증한다. */
class RestClientNotionTokenClientTest {

    private static final String CLIENT_ID = "test-client-id";
    private static final String CLIENT_SECRET = "secret-client-credential";
    private static final String AUTHORIZATION_CODE = "secret-authorization-code";
    private static final URI TOKEN_URI = URI.create("https://api.notion.com/v1/oauth/token");

    private MockRestServiceServer server;
    private RestClientNotionTokenClient client;

    /** 각 테스트가 외부 네트워크 없이 독립적인 RestClient 요청을 검증하도록 Mock 서버를 연결한다. */
    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new RestClientNotionTokenClient(builder.build(), properties());
    }

    /** 필수 헤더, Basic 인증과 authorization_code body를 정확한 token endpoint로 보내야 한다. */
    @Test
    void sendsRequiredAuthorizationCodeRequest() {
        server.expect(once(), requestTo(TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, expectedBasicAuthorization()))
                .andExpect(header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(header("Notion-Version", "2026-03-11"))
                .andExpect(content().json("""
                        {
                          "grant_type": "authorization_code",
                          "code": "secret-authorization-code",
                          "redirect_uri": "http://localhost:8080/api/notion/oauth/callback"
                        }
                        """))
                .andRespond(withSuccess(successResponse(), MediaType.APPLICATION_JSON));

        client.exchangeAuthorizationCode(AUTHORIZATION_CODE);

        server.verify();
    }

    /** 정상 응답의 token, Workspace, Bot, Owner와 template 정보를 내부 결과로 변환해야 한다. */
    @Test
    void mapsSuccessfulResponse() {
        server.expect(requestTo(TOKEN_URI))
                .andRespond(withSuccess(successResponse(), MediaType.APPLICATION_JSON));

        NotionTokenExchangeResult result = client.exchangeAuthorizationCode(AUTHORIZATION_CODE);

        assertThat(result.accessToken()).isEqualTo("access-token-value");
        assertThat(result.refreshToken()).isEqualTo("refresh-token-value");
        assertThat(result.tokenType()).isEqualTo("bearer");
        assertThat(result.botId()).isEqualTo("bot-id");
        assertThat(result.workspaceId()).isEqualTo("workspace-id");
        assertThat(result.workspaceName()).isEqualTo("workspace-name");
        assertThat(result.workspaceIcon()).isEqualTo("https://example.com/icon.png");
        assertThat(result.owner()).isEqualTo(new NotionOwnerInfo("user", "owner-id"));
        assertThat(result.duplicatedTemplateId()).isEqualTo("template-id");
        assertThat(result.supportsRefresh()).isTrue();
    }

    /** Notion이 nullable로 정의한 필드는 null인 상태로 손실 없이 내부 결과에 전달해야 한다. */
    @Test
    void mapsNullableResponseFields() {
        server.expect(requestTo(TOKEN_URI))
                .andRespond(withSuccess("""
                        {
                          "access_token": "access-token-value",
                          "refresh_token": null,
                          "token_type": "bearer",
                          "bot_id": "bot-id",
                          "workspace_id": "workspace-id",
                          "workspace_name": null,
                          "workspace_icon": null,
                          "owner": {"type": "user", "user": {"id": "owner-id"}},
                          "duplicated_template_id": null,
                          "request_id": "request-id"
                        }
                        """, MediaType.APPLICATION_JSON));

        NotionTokenExchangeResult result = client.exchangeAuthorizationCode(AUTHORIZATION_CODE);

        assertThat(result.refreshToken()).isNull();
        assertThat(result.workspaceName()).isNull();
        assertThat(result.workspaceIcon()).isNull();
        assertThat(result.duplicatedTemplateId()).isNull();
        assertThat(result.supportsRefresh()).isFalse();
    }

    /** 2xx라도 필수 필드가 누락된 응답은 저장 가능한 token 결과가 아니므로 INVALID_RESPONSE로 거부한다. */
    @Test
    void rejectsSuccessfulResponseMissingRequiredField() {
        server.expect(requestTo(TOKEN_URI))
                .andRespond(withSuccess("""
                        {"token_type":"bearer","bot_id":"bot-id","workspace_id":"workspace-id",
                         "owner":{"type":"user","user":{"id":"owner-id"}},"request_id":"request-id"}
                        """, MediaType.APPLICATION_JSON));

        assertFailureCode("INVALID_RESPONSE");
    }

    /** HTTP 상태는 응답 원문과 무관하게 사전에 정의된 내부 실패 code로 변환해야 한다. */
    @ParameterizedTest
    @MethodSource("httpErrorMappings")
    void mapsHttpErrors(HttpStatus status, String expectedCode) {
        server.expect(requestTo(TOKEN_URI))
                .andRespond(withStatus(status)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"provider-code\",\"message\":\"provider-message\"}"));

        assertFailureCode(expectedCode);
    }

    /** 연결 실패와 같은 I/O 예외는 공급자 응답 오류와 구분해 NETWORK_ERROR로 변환해야 한다. */
    @Test
    void mapsNetworkFailure() {
        server.expect(requestTo(TOKEN_URI))
                .andRespond(withException(new IOException("network unavailable")));

        assertFailureCode("NETWORK_ERROR");
    }

    /** 파싱할 수 없는 2xx JSON은 HTTP 성공으로 오인하지 않고 INVALID_RESPONSE로 거부해야 한다. */
    @Test
    void mapsMalformedSuccessfulResponse() {
        server.expect(requestTo(TOKEN_URI))
                .andRespond(withSuccess("not-json", MediaType.APPLICATION_JSON));

        assertFailureCode("INVALID_RESPONSE");
    }

    /** 외부 오류 body, authorization code, Basic 자격 증명과 token은 예외 메시지에 노출하지 않아야 한다. */
    @Test
    void neverExposesSensitiveValuesInException() {
        String providerBody = "provider-body-with-access-token-value";
        server.expect(requestTo(TOKEN_URI))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(providerBody));

        assertThatThrownBy(() -> client.exchangeAuthorizationCode(AUTHORIZATION_CODE))
                .isInstanceOfSatisfying(NotionTokenExchangeException.class, exception ->
                        assertThat(exception.getMessage())
                                .doesNotContain(providerBody)
                                .doesNotContain(AUTHORIZATION_CODE)
                                .doesNotContain(CLIENT_SECRET)
                                .doesNotContain(expectedBasicAuthorization())
                                .doesNotContain("access-token-value"));
    }

    private void assertFailureCode(String expectedCode) {
        assertThatThrownBy(() -> client.exchangeAuthorizationCode(AUTHORIZATION_CODE))
                .isInstanceOfSatisfying(NotionTokenExchangeException.class, exception ->
                        assertThat(exception.failure().code()).isEqualTo(expectedCode));
    }

    private String successResponse() {
        return """
                {
                  "access_token": "access-token-value",
                  "refresh_token": "refresh-token-value",
                  "token_type": "bearer",
                  "bot_id": "bot-id",
                  "workspace_id": "workspace-id",
                  "workspace_name": "workspace-name",
                  "workspace_icon": "https://example.com/icon.png",
                  "owner": {"type": "user", "user": {"id": "owner-id"}},
                  "duplicated_template_id": "template-id",
                  "request_id": "request-id"
                }
                """;
    }

    private String expectedBasicAuthorization() {
        String credentials = CLIENT_ID + ":" + CLIENT_SECRET;
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private NotionOAuthProperties properties() {
        return new NotionOAuthProperties(
                CLIENT_ID,
                CLIENT_SECRET,
                URI.create("http://localhost:8080/api/notion/oauth/callback"),
                URI.create("https://api.notion.com/v1/oauth/authorize"),
                TOKEN_URI,
                URI.create("https://api.notion.com/v1/oauth/revoke"),
                "2026-03-11",
                "cookie-encryption-key",
                Duration.ofMinutes(5),
                URI.create("http://localhost:3000"),
                true,
                Set.of("/notion/complete")
        );
    }

    private static Stream<Arguments> httpErrorMappings() {
        return Stream.of(
                Arguments.of(HttpStatus.BAD_REQUEST, "AUTHORIZATION_CODE_REJECTED"),
                Arguments.of(HttpStatus.UNAUTHORIZED, "CLIENT_AUTHENTICATION_FAILED"),
                Arguments.of(HttpStatus.FORBIDDEN, "CLIENT_AUTHENTICATION_FAILED"),
                Arguments.of(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED"),
                Arguments.of(HttpStatus.INTERNAL_SERVER_ERROR, "PROVIDER_UNAVAILABLE"),
                Arguments.of(HttpStatus.BAD_GATEWAY, "PROVIDER_UNAVAILABLE"),
                Arguments.of(HttpStatus.NOT_FOUND, "UNKNOWN_PROVIDER_ERROR")
        );
    }
}
