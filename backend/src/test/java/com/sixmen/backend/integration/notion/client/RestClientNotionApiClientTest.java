package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.notion.config.NotionApiProperties;
import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
    private static final URI PAGE_MARKDOWN_URI = URI.create("https://api.notion.com/v1/pages/page-id/markdown");
    private static final URI PAGES_URI = URI.create("https://api.notion.com/v1/pages");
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
    void searchPages_sendsSortedPageSearchRequestAndExcludesDatabaseRows() {
        server.expect(once(), requestTo(SEARCH_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
                .andExpect(header("Notion-Version", "2026-03-11"))
                .andExpect(content().json("""
                        {"filter":{"property":"object","value":"page"},
                         "sort":{"direction":"descending","timestamp":"last_edited_time"},
                         "start_cursor":"cursor-1","page_size":100}
                        """))
                .andRespond(withSuccess(pageSearchResponse(), MediaType.APPLICATION_JSON));

        NotionPageSearchResult result = client.searchPages(ACCESS_TOKEN, "cursor-1", 100);

        assertThat(result.nextCursor()).isEqualTo("cursor-2");
        assertThat(result.pages()).extracting(NotionPageSummary::id)
                .containsExactly("workspace-page", "child-page");
        assertThat(result.pages().getFirst()).satisfies(page -> {
            assertThat(page.title()).isEqualTo("Roadmap 2026");
            assertThat(page.url()).isEqualTo("https://www.notion.so/workspace-page");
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
                        {"filter":{"property":"object","value":"page"},
                         "sort":{"direction":"descending","timestamp":"last_edited_time"},
                         "page_size":100}
                        """))
                .andExpect(content().string(not(containsString("\"query\""))))
                .andExpect(content().string(not(containsString("\"start_cursor\""))))
                .andRespond(withSuccess(pageSearchResponse(), MediaType.APPLICATION_JSON));

        client.searchPages(ACCESS_TOKEN, null, 100);

        server.verify();
    }

    /** Database 생성은 부모·제목·초기 Data Source 속성을 Notion의 2026 API 계약으로 전송해야 한다. */
    @Test
    void createDatabase_sendsParentTitleAndInitialDataSourceProperties() {
        server.expect(requestTo(URI.create("https://api.notion.com/v1/databases")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
                .andExpect(header("Notion-Version", "2026-03-11"))
                .andExpect(content().json("""
                        {"parent":{"type":"page_id","page_id":"parent-page-id"},
                         "title":[{"type":"text","text":{"content":"회의록"}}],
                         "initial_data_source":{"properties":{
                           "회의명":{"title":{}},"회의 일시":{"date":{}},"참석자":{"people":{}},
                           "회의 유형":{"select":{"options":[{"name":"정기 회의"},{"name":"기획"},{"name":"기술"},{"name":"회고"},{"name":"기타"}]}},
                           "상태":{"select":{"options":[{"name":"예정"},{"name":"진행 중"},{"name":"완료"}]}},
                           "태그":{"multi_select":{"options":[]}},"생성 일시":{"created_time":{}},"수정 일시":{"last_edited_time":{}}
                         }}}
                        """))
                .andRespond(withSuccess("{\"object\":\"database\",\"id\":\"database-id\"}", MediaType.APPLICATION_JSON));

        assertThat(client.createDatabase(ACCESS_TOKEN, "parent-page-id", NotionDatabasePurpose.MEETING).id())
                .isEqualTo("database-id");
        server.verify();
    }

    /** Database 조회는 생성 후 재사용에 필요한 URL과 Data Source ID만 내부 모델에 보존해야 한다. */
    @Test
    void retrieveDatabase_mapsUrlAndInitialDataSourceIds() {
        server.expect(requestTo(URI.create("https://api.notion.com/v1/databases/database-id")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"object":"database","id":"database-id","url":"https://www.notion.so/database-id",
                         "data_sources":[{"id":"data-source-id","name":"회의록"}]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.retrieveDatabase(ACCESS_TOKEN, "database-id"))
                .isEqualTo(new NotionDatabaseResource(
                        "database-id", "https://www.notion.so/database-id", List.of("data-source-id")));
        server.verify();
    }

    /** Markdown 본문은 block 변환 없이 원문 그대로 Notion Page API에 전달한다. */
    @Test
    void createPage_sendsRawMarkdownWithoutChildren() {
        String markdown = "\n# Agenda\n\n- item  \n";
        server.expect(requestTo(PAGES_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
                .andExpect(header("Notion-Version", "2026-03-11"))
                .andExpect(jsonPath("$.parent.data_source_id").value("data-source-id"))
                .andExpect(jsonPath("$.properties.회의명.title[0].text.content").value("Sprint Planning"))
                .andExpect(jsonPath("$.markdown").value(markdown))
                .andExpect(jsonPath("$.children").doesNotExist())
                .andRespond(withSuccess("""
                        {"object":"page","id":"page-created","url":"https://www.notion.so/page-created"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.createPage(ACCESS_TOKEN, "data-source-id", "회의명", "Sprint Planning", markdown))
                .isEqualTo(new NotionCreatedPage("page-created", "https://www.notion.so/page-created"));
        server.verify();
    }

    /** 생성 성공 응답의 URL이 없으면 프런트가 원본 문서 이동을 할 수 없으므로 잘못된 provider 응답으로 분류한다. */
    @Test
    void createPage_rejectsSuccessResponseWithEmptyUrl() {
        server.expect(requestTo(PAGES_URI))
                .andRespond(withSuccess("{\"object\":\"page\",\"id\":\"page-created\",\"url\":\"\"}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.createPage(ACCESS_TOKEN, "data-source-id", "회의명", "Sprint Planning", "# markdown"))
                .isInstanceOfSatisfying(NotionApiException.class, exception ->
                        assertThat(exception.failure()).isEqualTo(NotionApiFailure.INVALID_RESPONSE));
        server.verify();
    }

    /** 생성 성공은 후속 이동에 필요한 식별자와 URL이 모두 있을 때만 신뢰한다. */
    @Test
    void createPage_rejectsSuccessResponseWithEmptyId() {
        server.expect(requestTo(PAGES_URI))
                .andRespond(withSuccess("{\"id\":\"\",\"url\":\"https://www.notion.so/page-created\"}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.createPage(ACCESS_TOKEN, "data-source-id", "회의명", "Sprint Planning", "# markdown"))
                .isInstanceOfSatisfying(NotionApiException.class, exception ->
                        assertThat(exception.failure()).isEqualTo(NotionApiFailure.INVALID_RESPONSE));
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

    /** Markdown 조회는 전용 endpoint를 한 번 호출하고 Notion 확장 태그와 공백을 가공하지 않아야 한다. */
    @Test
    void retrievePageMarkdown_sendsSingleGetAndPreservesRawMarkdown() {
        String markdown = "\n# Agenda\n\n<page url=\"https://notion.so/child\">Child</page>  \n";
        server.expect(once(), requestTo(PAGE_MARKDOWN_URI))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(header("Notion-Version", "2026-03-11"))
                .andRespond(withSuccess("""
                        {"object":"page_markdown","id":"page-id",
                         "markdown":"\\n# Agenda\\n\\n<page url=\\\"https://notion.so/child\\\">Child</page>  \\n",
                         "truncated":true,"unknown_block_ids":["unknown-id"],
                         "developer_survey":"https://example.com/survey","request_id":"req-secret"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.retrievePageMarkdown(ACCESS_TOKEN, "page-id")).isEqualTo(markdown);
        server.verify();
    }

    @Test
    @DisplayName("Markdown 조회_특수 블록 포함_원문을 그대로 반환한다")
    void retrievePageMarkdown_specialBlocks_preservesRawMarkdown() {
        String markdown = """
                > [!NOTE]
                > 발표 시연용 콜아웃

                ```mermaid
                flowchart LR
                    A --> B
                ```

                <details><summary>상세</summary>내용</details>
                """;
        server.expect(once(), requestTo(PAGE_MARKDOWN_URI))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"object":"page_markdown","id":"page-id",
                         "markdown":"> [!NOTE]\\n> 발표 시연용 콜아웃\\n\\n```mermaid\\nflowchart LR\\n    A --> B\\n```\\n\\n<details><summary>상세</summary>내용</details>\\n"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.retrievePageMarkdown(ACCESS_TOKEN, "page-id")).isEqualTo(markdown);
        server.verify();
    }

    /** 2xx여도 markdown 필드가 없으면 성공으로 위장하지 않고 안전한 Provider 응답 오류로 처리한다. */
    @Test
    void retrievePageMarkdown_rejectsMissingMarkdown() {
        server.expect(requestTo(PAGE_MARKDOWN_URI))
                .andRespond(withSuccess("{\"object\":\"page_markdown\",\"id\":\"page-id\"}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.retrievePageMarkdown(ACCESS_TOKEN, "page-id"))
                .isInstanceOfSatisfying(NotionApiException.class, exception ->
                        assertThat(exception.failure()).isEqualTo(NotionApiFailure.INVALID_RESPONSE));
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

    /** Rate limit 응답의 양의 Retry-After 초만 안전한 재시도 대기 시간으로 전달한다. */
    @Test
    void mapsPositiveRetryAfterFromRateLimitResponse() {
        server.expect(requestTo(USERS_ME_URI))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .header(HttpHeaders.RETRY_AFTER, "2")
                        .body("provider body must not escape"));

        assertThatThrownBy(() -> client.retrieveCurrentBot(ACCESS_TOKEN))
                .isInstanceOfSatisfying(NotionApiException.class, exception -> {
                    assertThat(exception.failure()).isEqualTo(NotionApiFailure.RATE_LIMITED);
                    assertThat(exception.retryAfter()).contains(Duration.ofSeconds(2));
                });
    }

    /** 숫자가 아니거나 0 이하인 Retry-After 값은 provider body 대신 빈 메타데이터로 정규화한다. */
    @ParameterizedTest
    @MethodSource("invalidRetryAfterValues")
    void ignoresInvalidRetryAfterFromRateLimitResponse(String retryAfter) {
        server.expect(requestTo(USERS_ME_URI))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .header(HttpHeaders.RETRY_AFTER, retryAfter)
                        .body("provider body must not escape"));

        assertThatThrownBy(() -> client.retrieveCurrentBot(ACCESS_TOKEN))
                .isInstanceOfSatisfying(NotionApiException.class, exception ->
                        assertThat(exception.retryAfter()).isEmpty());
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
                Arguments.of(HttpStatus.BAD_REQUEST, NotionApiFailure.valueOf("BAD_REQUEST"))
        );
    }

    private static Stream<String> invalidRetryAfterValues() {
        return Stream.of("not-a-number", "0", "-1");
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
                {"object":"list","results":[%s,%s,%s,%s],"next_cursor":"cursor-2","has_more":true}
                """.formatted(
                        pageResponse("workspace-page", "{\"type\":\"workspace\",\"workspace\":true}"),
                        pageResponse("child-page", "{\"type\":\"page_id\",\"page_id\":\"workspace-page\"}"),
                        pageResponse("legacy-row", "{\"type\":\"database_id\",\"database_id\":\"database-id\"}"),
                        pageResponse("data-source-row", "{\"type\":\"data_source_id\",\"data_source_id\":\"data-source-id\"}"));
    }

    /** title 속성, URL, emoji icon, 마지막 수정 시각을 포함한 최소 Page 응답을 제공한다. */
    private String pageResponse() {
        return pageResponse("{\"type\":\"emoji\",\"emoji\":\"🚀\"}");
    }

    /** icon 변형별 Client 평탄화 계약을 검증할 수 있는 최소 Page 응답을 제공한다. */
    private String pageResponse(String iconJson) {
        return pageResponse("page-id", "{\"type\":\"workspace\",\"workspace\":true}", iconJson);
    }

    private String pageResponse(String pageId, String parentJson) {
        return pageResponse(pageId, parentJson, "{\"type\":\"emoji\",\"emoji\":\"\uD83D\uDE80\"}");
    }

    private String pageResponse(String pageId, String parentJson, String iconJson) {
        return """
                {"object":"page","id":"%s","url":"https://www.notion.so/%s",
                 "last_edited_time":"2026-07-28T01:02:03.000Z",
                 "icon":%s,
                 "parent":%s,
                 "properties":{"title":{"id":"title","type":"title",
                 "title":[{"type":"text","plain_text":"Roadmap ","text":{"content":"Roadmap "}},
                 {"type":"text","plain_text":"2026","text":{"content":"2026"}}]}}}
                """.formatted(pageId, pageId, iconJson, parentJson);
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
