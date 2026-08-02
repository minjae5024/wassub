package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.notion.config.NotionApiProperties;
import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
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

/** Mock HTTP 서버로 Notion users/me 요청 계약과 안전한 실패 분류를 검증한다. */
class RestClientNotionApiClientTest {

    private static final URI USERS_ME_URI = URI.create("https://api.notion.com/v1/users/me");
    private static final URI SEARCH_URI = URI.create("https://api.notion.com/v1/search");
    private static final URI PAGE_URI = URI.create("https://api.notion.com/v1/pages/page-id");
    private static final String ACCESS_TOKEN = "secret-access-token";

    private MockRestServiceServer server;
    private RestClientNotionApiClient client;

    /** 각 테스트가 실제 provider 네트워크 없이 독립적으로 RestClient 동작을 검증하도록 Mock 서버를 연결한다. */
    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new RestClientNotionApiClient(builder.build(), apiProperties(), oauthProperties());
    }

    /** users/me 호출은 설정된 API version과 bearer token을 JSON 요청 헤더에만 포함해야 한다. */
    @Test
    void sendsRequiredUsersMeRequest() {
        server.expect(once(), requestTo(USERS_ME_URI))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(header("Notion-Version", "2026-03-11"))
                .andRespond(withSuccess(successResponse(), MediaType.APPLICATION_JSON));

        client.retrieveCurrentBot(ACCESS_TOKEN);

        server.verify();
    }

    /** 정상 bot 응답의 식별자와 표시 가능한 workspace 정보를 내부 모델로 변환해야 한다. */
    @Test
    void mapsSuccessfulBotResponse() {
        server.expect(requestTo(USERS_ME_URI))
                .andRespond(withSuccess(successResponse(), MediaType.APPLICATION_JSON));

        NotionBotUser result = client.retrieveCurrentBot(ACCESS_TOKEN);

        assertThat(result.id()).isEqualTo("bot-id");
        assertThat(result.name()).isEqualTo("Notion Bot");
        assertThat(result.avatarUrl()).isEqualTo("https://example.com/avatar.png");
        assertThat(result.workspaceId()).isEqualTo("workspace-id");
        assertThat(result.workspaceName()).isEqualTo("Workspace");
    }

    /** Search API는 인증·버전 헤더와 페이지 전용 cursor 요청을 전달하고 표시용 페이지 목록을 변환해야 한다. */
    @Test
    void searchPages_sendsPageSearchRequestAndMapsResult() {
        server.expect(once(), requestTo(SEARCH_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
                .andExpect(header("Notion-Version", "2026-03-11"))
                .andExpect(content().json("""
                        {"query":"roadmap","filter":{"property":"object","value":"page"},
                         "start_cursor":"cursor-1","page_size":20}
                        """))
                .andRespond(withSuccess(pageSearchResponse(), MediaType.APPLICATION_JSON));

        NotionPageSearchResult result = client.searchPages(ACCESS_TOKEN, "roadmap", "cursor-1", 20);

        assertThat(result.nextCursor()).isEqualTo("cursor-2");
        assertThat(result.pages()).singleElement().satisfies(page -> {
            assertThat(page.id()).isEqualTo("page-id");
            assertThat(page.title()).isEqualTo("Roadmap 2026");
            assertThat(page.url()).isEqualTo("https://www.notion.so/page-id");
            assertThat(page.icon()).isEqualTo("\uD83D\uDE80");
            assertThat(page.lastEditedTime()).isEqualTo("2026-07-28T01:02:03.000Z");
        });
        server.verify();
    }

    /** 최초 검색은 provider가 cursor를 받지 않았다고 구분할 수 있도록 null JSON 필드를 전송하지 않아야 한다. */
    @Test
    void searchPages_omitsStartCursorFromInitialRequest() {
        server.expect(once(), requestTo(SEARCH_URI))
                .andExpect(content().json("""
                        {"query":"roadmap","filter":{"property":"object","value":"page"},"page_size":20}
                        """))
                .andExpect(content().string(not(containsString("\"start_cursor\""))))
                .andRespond(withSuccess(pageSearchResponse(), MediaType.APPLICATION_JSON));

        client.searchPages(ACCESS_TOKEN, "roadmap", null, 20);

        server.verify();
    }

    /** Notion이 지원하는 각 icon 변형은 사용자가 볼 수 있는 emoji 또는 URL 문자열로 평탄화해야 한다. */
    @ParameterizedTest
    @MethodSource("pageIconMappings")
    void retrievePage_mapsSupportedIconVariants(String iconJson, String expectedIcon) {
        server.expect(once(), requestTo(PAGE_URI))
                .andRespond(withSuccess(pageResponse(iconJson), MediaType.APPLICATION_JSON));

        NotionPageSummary result = client.retrievePage(ACCESS_TOKEN, "page-id");

        assertThat(result.icon()).isEqualTo(expectedIcon);
        server.verify();
    }

    /** 페이지 조회는 외부 ID를 문자열 결합하지 않고 단일 path segment로 조립해 표시 정보를 반환해야 한다. */
    @Test
    void retrievePage_usesPageIdPathSegmentAndMapsSummary() {
        server.expect(once(), requestTo(PAGE_URI))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(pageResponse(), MediaType.APPLICATION_JSON));

        NotionPageSummary result = client.retrievePage(ACCESS_TOKEN, "page-id");

        assertThat(result.id()).isEqualTo("page-id");
        assertThat(result.title()).isEqualTo("Roadmap 2026");
        assertThat(result.url()).isEqualTo("https://www.notion.so/page-id");
        assertThat(result.icon()).isEqualTo("\uD83D\uDE80");
        assertThat(result.lastEditedTime()).isEqualTo("2026-07-28T01:02:03.000Z");
        server.verify();
    }

    /** Notion이 선택 항목으로 제공하는 표시 정보는 null인 상태로 보존해야 한다. */
    @Test
    void mapsNullableDisplayFields() {
        server.expect(requestTo(USERS_ME_URI))
                .andRespond(withSuccess("""
                        {"object":"user","id":"bot-id","type":"bot","name":null,
                         "avatar_url":null,"bot":{"workspace_id":null,"workspace_name":null}}
                        """, MediaType.APPLICATION_JSON));

        NotionBotUser result = client.retrieveCurrentBot(ACCESS_TOKEN);

        assertThat(result.name()).isNull();
        assertThat(result.avatarUrl()).isNull();
        assertThat(result.workspaceId()).isNull();
        assertThat(result.workspaceName()).isNull();
    }

    /** type이 bot인 성공 응답에 bot 객체가 없으면 workspace 구조를 검증할 수 없으므로 거부해야 한다. */
    @Test
    void rejectsSuccessfulResponseMissingBotObject() {
        server.expect(requestTo(USERS_ME_URI))
                .andRespond(withSuccess("""
                        {"object":"user","id":"bot-id","type":"bot","name":null,"avatar_url":null}
                        """, MediaType.APPLICATION_JSON));

        assertFailure(NotionApiFailure.INVALID_RESPONSE);
    }

    /** type이 bot인 성공 응답의 bot 객체가 null이면 잘못된 provider 응답으로 분류해야 한다. */
    @Test
    void rejectsSuccessfulResponseWithNullBotObject() {
        server.expect(requestTo(USERS_ME_URI))
                .andRespond(withSuccess("""
                        {"object":"user","id":"bot-id","type":"bot","name":null,
                         "avatar_url":null,"bot":null}
                        """, MediaType.APPLICATION_JSON));

        assertFailure(NotionApiFailure.INVALID_RESPONSE);
    }

    /** HTTP 상태는 provider body를 신뢰하지 않고 사전에 정한 내부 실패 유형으로 변환해야 한다. */
    @ParameterizedTest
    @MethodSource("httpErrorMappings")
    void mapsHttpErrors(HttpStatus status, NotionApiFailure expectedFailure) {
        server.expect(requestTo(USERS_ME_URI))
                .andRespond(withStatus(status)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"provider-code\",\"message\":\"provider-message\"}"));

        assertFailure(expectedFailure);
    }

    /** I/O 수준의 연결 실패는 HTTP provider 오류와 구분해 NETWORK_ERROR로 변환해야 한다. */
    @Test
    void mapsNetworkFailure() {
        server.expect(requestTo(USERS_ME_URI))
                .andRespond(withException(new IOException("network unavailable")));

        assertFailure(NotionApiFailure.NETWORK_ERROR);
    }

    /** JSON 형식이나 provider 불변식이 잘못된 2xx 응답은 성공으로 취급하지 않아야 한다. */
    @Test
    void mapsMalformedSuccessfulResponse() {
        server.expect(requestTo(USERS_ME_URI))
                .andRespond(withSuccess("not-json", MediaType.APPLICATION_JSON));

        assertFailure(NotionApiFailure.INVALID_RESPONSE);
    }

    /** 오류 body와 access token은 예외 메시지와 문자열 표현 어디에도 노출하지 않아야 한다. */
    @Test
    void neverExposesTokenOrProviderBody() {
        String providerBody = "provider-body-with-secret-access-token";
        server.expect(requestTo(USERS_ME_URI))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(providerBody));

        assertThatThrownBy(() -> client.retrieveCurrentBot(ACCESS_TOKEN))
                .isInstanceOfSatisfying(NotionApiException.class, exception -> {
                    assertThat(exception.getMessage())
                            .doesNotContain(providerBody)
                            .doesNotContain(ACCESS_TOKEN);
                    assertThat(exception.toString())
                            .doesNotContain(providerBody)
                            .doesNotContain(ACCESS_TOKEN);
                });
    }

    /** 기대한 실패 분류를 예외의 문자열이 아닌 구조화된 필드로 확인한다. */
    private void assertFailure(NotionApiFailure expectedFailure) {
        assertThatThrownBy(() -> client.retrieveCurrentBot(ACCESS_TOKEN))
                .isInstanceOfSatisfying(NotionApiException.class, exception ->
                        assertThat(exception.failure()).isEqualTo(expectedFailure));
    }

    /** 검증할 모든 HTTP 상태와 내부 실패 정책의 대응을 제공한다. */
    private static Stream<Arguments> httpErrorMappings() {
        return Stream.of(
                Arguments.of(HttpStatus.UNAUTHORIZED, NotionApiFailure.UNAUTHORIZED),
                Arguments.of(HttpStatus.FORBIDDEN, NotionApiFailure.FORBIDDEN),
                Arguments.of(HttpStatus.NOT_FOUND, NotionApiFailure.NOT_FOUND),
                Arguments.of(HttpStatus.CONFLICT, NotionApiFailure.CONFLICT),
                Arguments.of(HttpStatus.TOO_MANY_REQUESTS, NotionApiFailure.RATE_LIMITED),
                Arguments.of(HttpStatus.INTERNAL_SERVER_ERROR, NotionApiFailure.PROVIDER_UNAVAILABLE),
                Arguments.of(HttpStatus.BAD_GATEWAY, NotionApiFailure.PROVIDER_UNAVAILABLE),
                Arguments.of(HttpStatus.BAD_REQUEST, NotionApiFailure.UNKNOWN_PROVIDER_ERROR)
        );
    }

    /** Page icon 공식 변형과 무버전 응답 모델에 담을 표시 문자열의 대응을 제공한다. */
    private static Stream<Arguments> pageIconMappings() {
        return Stream.of(
                Arguments.of("{\"type\":\"emoji\",\"emoji\":\"🎯\"}", "🎯"),
                Arguments.of(
                        "{\"type\":\"file\",\"file\":{\"url\":\"https://cdn.example.com/icon.png\"}}",
                        "https://cdn.example.com/icon.png"),
                Arguments.of(
                        "{\"type\":\"external\",\"external\":{\"url\":\"https://example.com/icon.png\"}}",
                        "https://example.com/icon.png"),
                Arguments.of(
                        "{\"type\":\"custom_emoji\",\"custom_emoji\":{\"url\":\"https://cdn.example.com/custom.png\"}}",
                        "https://cdn.example.com/custom.png")
        );
    }

    /** Notion 공식 users/me 응답 구조 중 Client가 소비하는 전체 필드를 제공한다. */
    private String successResponse() {
        return """
                {
                  "object": "user",
                  "id": "bot-id",
                  "type": "bot",
                  "name": "Notion Bot",
                  "avatar_url": "https://example.com/avatar.png",
                  "bot": {
                    "workspace_id": "workspace-id",
                    "workspace_name": "Workspace"
                  },
                  "request_id": "request-id"
                }
                """;
    }

    /** Search 응답의 results 배열과 next_cursor를 검증할 수 있는 Notion 페이지 응답을 제공한다. */
    private String pageSearchResponse() {
        return """
                {"object":"list","results":[%s],"next_cursor":"cursor-2","has_more":true}
                """.formatted(pageResponse());
    }

    /** title 속성, URL, emoji icon, 마지막 수정 시각을 포함한 최소 Page 응답을 제공한다. */
    private String pageResponse() {
        return pageResponse("{\"type\":\"emoji\",\"emoji\":\"🚀\"}");
    }

    /** icon 변형별 Client 평탄화 계약을 검증할 수 있는 최소 Page 응답을 제공한다. */
    private String pageResponse(String iconJson) {
        return """
                {"object":"page","id":"page-id","url":"https://www.notion.so/page-id",
                 "last_edited_time":"2026-07-28T01:02:03.000Z",
                 "icon":%s,
                 "properties":{"title":{"id":"title","type":"title",
                 "title":[{"type":"text","plain_text":"Roadmap ","text":{"content":"Roadmap "}},
                 {"type":"text","plain_text":"2026","text":{"content":"2026"}}]}}}
                """.formatted(iconJson);
    }

    /** 테스트 전용의 유효한 API 설정을 제공한다. */
    private NotionApiProperties apiProperties() {
        return new NotionApiProperties(URI.create("https://api.notion.com"));
    }

    /** API version을 포함한 테스트 전용 OAuth 공개 설정을 제공한다. */
    private NotionOAuthProperties oauthProperties() {
        return new NotionOAuthProperties(
                "test-client-id",
                "test-client-secret",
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
