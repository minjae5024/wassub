package com.sixmen.backend.integration.notion.client;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.sixmen.backend.integration.notion.config.NotionApiProperties;
import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePropertyDefinition;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePropertyType;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Spring RestClient로 Notion bot과 페이지 검색·단건 조회를 수행한다.
 *
 * <p>페이지 응답은 모든 title 조각을 순서대로 결합하고, 공식 icon 변형을 하나의 표시 문자열로
 * 평탄화하여 애플리케이션이 provider 전용 JSON 구조에 의존하지 않도록 한다.
 */
public final class RestClientNotionApiClient implements NotionApiClient {

    private static final String NOTION_VERSION_HEADER = "Notion-Version";

    private final RestClient restClient;
    private final NotionApiProperties apiProperties;
    private final NotionOAuthProperties oauthProperties;

    /** 공통 timeout 정책이 적용된 HTTP 실행기와 검증된 Notion 설정을 주입받는다. */
    public RestClientNotionApiClient(
            RestClient restClient,
            NotionApiProperties apiProperties,
            NotionOAuthProperties oauthProperties
    ) {
        this.restClient = Objects.requireNonNull(restClient, "restClient");
        this.apiProperties = Objects.requireNonNull(apiProperties, "apiProperties");
        this.oauthProperties = Objects.requireNonNull(oauthProperties, "oauthProperties");
    }

    /**
     * 현재 access token으로 권한 수준과 무관한 users/me endpoint를 한 번 호출한다.
     * token과 provider 오류 원문은 요청 헤더와 원인 체인에만 한정하고 예외 메시지로 복사하지 않는다.
     */
    @Override
    public NotionBotUser retrieveCurrentBot(String accessToken) {
        requireNonBlank(accessToken, "accessToken");

        try {
            BotUserResponse response = restClient.get()
                    .uri(usersMeUri())
                    .headers(headers -> applyHeaders(headers, accessToken))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw failureFor(providerResponse.getStatusCode().value(), providerResponse.getHeaders());
                    })
                    .body(BotUserResponse.class);
            return toBotUser(response);
        } catch (NotionApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new NotionApiException(NotionApiFailure.NETWORK_ERROR, exception);
        } catch (RestClientException | IllegalArgumentException | NullPointerException exception) {
            throw new NotionApiException(NotionApiFailure.INVALID_RESPONSE, exception);
        }
    }

    /** Notion Search API에 Page 객체만 검색하도록 요청하고 결과 cursor를 원본 그대로 반환한다. */
    /** 접근 가능한 일반 Page를 최근 수정 순으로 검색하고 provider cursor를 보존한다. */
    @Override
    public NotionPageSearchResult searchPages(String accessToken, String startCursor, int pageSize) {
        requireNonBlank(accessToken, "accessToken");
        try {
            PageSearchResponse response = restClient.post()
                    .uri(searchUri())
                    .headers(headers -> applyHeaders(headers, accessToken))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new PageSearchRequest(
                            new PageFilter("object", "page"),
                            new PageSort("descending", "last_edited_time"),
                            startCursor,
                            pageSize))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw failureFor(providerResponse.getStatusCode().value(), providerResponse.getHeaders());
                    })
                    .body(PageSearchResponse.class);
            return toPageSearchResult(response);
        } catch (NotionApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new NotionApiException(NotionApiFailure.NETWORK_ERROR, exception);
        } catch (RestClientException | IllegalArgumentException | NullPointerException exception) {
            throw new NotionApiException(NotionApiFailure.INVALID_RESPONSE, exception);
        }
    }

    /** 외부 page ID를 URI path segment로 조립해 표시용 페이지 정보를 조회한다. */
    @Override
    public NotionPageSummary retrievePage(String accessToken, String pageId) {
        requireNonBlank(accessToken, "accessToken");
        requireNonBlank(pageId, "pageId");
        try {
            PageResponse response = restClient.get()
                    .uri(pageUri(pageId))
                    .headers(headers -> applyHeaders(headers, accessToken))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw failureFor(providerResponse.getStatusCode().value(), providerResponse.getHeaders());
                    })
                    .body(PageResponse.class);
            return toPageSummary(response);
        } catch (NotionApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new NotionApiException(NotionApiFailure.NETWORK_ERROR, exception);
        } catch (RestClientException | IllegalArgumentException | NullPointerException exception) {
            throw new NotionApiException(NotionApiFailure.INVALID_RESPONSE, exception);
        }
    }

    /** Notion Markdown endpoint가 렌더링한 문자열을 변환하지 않고 반환한다. */
    @Override
    public String retrievePageMarkdown(String accessToken, String pageId) {
        requireNonBlank(accessToken, "accessToken");
        requireNonBlank(pageId, "pageId");
        try {
            PageMarkdownResponse response = restClient.get()
                    .uri(pageMarkdownUri(pageId))
                    .headers(headers -> applyHeaders(headers, accessToken))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw failureFor(providerResponse.getStatusCode().value(), providerResponse.getHeaders());
                    })
                    .body(PageMarkdownResponse.class);
            return Objects.requireNonNull(
                    Objects.requireNonNull(response, "response").markdown(),
                    "response.markdown");
        } catch (NotionApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new NotionApiException(NotionApiFailure.NETWORK_ERROR, exception);
        } catch (RestClientException | IllegalArgumentException | NullPointerException exception) {
            throw new NotionApiException(NotionApiFailure.INVALID_RESPONSE, exception);
        }
    }

    /** 선택한 부모 Page 아래에 용도별 고정 title과 initial Data Source 속성을 생성한다. */
    @Override
    public NotionDatabaseResource createDatabase(String accessToken, String parentPageId, NotionDatabasePurpose purpose) {
        requireNonBlank(accessToken, "accessToken");
        requireNonBlank(parentPageId, "parentPageId");
        Objects.requireNonNull(purpose, "purpose");
        try {
            DatabaseResponse response = restClient.post()
                    .uri(databasesUri())
                    .headers(headers -> applyHeaders(headers, accessToken))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new CreateDatabaseRequest(
                            new DatabaseParent("page_id", parentPageId),
                            List.of(new DatabaseTitle("text", new DatabaseTitleText(purpose.databaseTitle()))),
                            new InitialDataSource(databaseProperties(purpose.properties()))))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw failureFor(providerResponse.getStatusCode().value(), providerResponse.getHeaders());
                    })
                    .body(DatabaseResponse.class);
            return toCreatedDatabaseResource(response);
        } catch (NotionApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new NotionApiException(NotionApiFailure.NETWORK_ERROR, exception);
        } catch (RestClientException | IllegalArgumentException | NullPointerException exception) {
            throw new NotionApiException(NotionApiFailure.INVALID_RESPONSE, exception);
        }
    }

    /** Database와 함께 생성된 Data Source 식별자를 상위 생성 흐름이 저장할 수 있도록 조회한다. */
    @Override
    public NotionDatabaseResource retrieveDatabase(String accessToken, String databaseId) {
        requireNonBlank(accessToken, "accessToken");
        requireNonBlank(databaseId, "databaseId");
        try {
            DatabaseResponse response = restClient.get()
                    .uri(databaseUri(databaseId))
                    .headers(headers -> applyHeaders(headers, accessToken))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw failureFor(providerResponse.getStatusCode().value(), providerResponse.getHeaders());
                    })
                    .body(DatabaseResponse.class);
            return toRetrievedDatabaseResource(response);
        } catch (NotionApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new NotionApiException(NotionApiFailure.NETWORK_ERROR, exception);
        } catch (RestClientException | IllegalArgumentException | NullPointerException exception) {
            throw new NotionApiException(NotionApiFailure.INVALID_RESPONSE, exception);
        }
    }

    /** 활성 Data Source 아래에 제목 속성과 원문 Markdown을 가진 Page를 생성한다. */
    @Override
    public NotionCreatedPage createPage(
            String accessToken,
            String dataSourceId,
            String titlePropertyName,
            String title,
            String markdown
    ) {
        requireNonBlank(accessToken, "accessToken");
        requireNonBlank(dataSourceId, "dataSourceId");
        requireNonBlank(titlePropertyName, "titlePropertyName");
        requireNonBlank(title, "title");
        requireNonBlank(markdown, "markdown");
        try {
            CreatedPageResponse response = restClient.post()
                    .uri(pagesUri())
                    .headers(headers -> applyHeaders(headers, accessToken))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new CreatePageRequest(
                            new PageParent("data_source_id", dataSourceId),
                            Map.of(titlePropertyName, titleProperty(title)),
                            markdown))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw failureFor(providerResponse.getStatusCode().value(), providerResponse.getHeaders());
                    })
                    .body(CreatedPageResponse.class);
            return toCreatedPage(response);
        } catch (NotionApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new NotionApiException(NotionApiFailure.NETWORK_ERROR, exception);
        } catch (RestClientException | IllegalArgumentException | NullPointerException exception) {
            throw new NotionApiException(NotionApiFailure.INVALID_RESPONSE, exception);
        }
    }

    /** Search endpoint는 POST body에 filter와 cursor를 받으므로 고정 경로만 별도로 조립한다. */
    private URI searchUri() {
        return UriComponentsBuilder.fromUri(apiProperties.baseUri()).pathSegment("v1", "search").build().toUri();
    }

    /** Database 생성 endpoint는 API base URI에서 고정 segment로 조합한다. */
    private URI databasesUri() {
        return UriComponentsBuilder.fromUri(apiProperties.baseUri()).pathSegment("v1", "databases").build().toUri();
    }

    /** Page 생성 endpoint는 data_source parent를 body로 받는 고정 경로다. */
    private URI pagesUri() {
        return UriComponentsBuilder.fromUri(apiProperties.baseUri()).pathSegment("v1", "pages").build().toUri();
    }

    /** 외부 Database ID는 URL 구조를 바꾸지 않도록 단일 path segment로 인코딩한다. */
    private URI databaseUri(String databaseId) {
        return UriComponentsBuilder.fromUri(apiProperties.baseUri())
                .pathSegment("v1", "databases", databaseId)
                .build()
                .toUri();
    }

    /** provider page ID를 단일 segment로 인코딩해 예약 문자가 URL 구조를 바꾸지 못하게 한다. */
    private URI pageUri(String pageId) {
        return UriComponentsBuilder.fromUri(apiProperties.baseUri()).pathSegment("v1", "pages", pageId).build().toUri();
    }

    /** Provider page ID를 단일 segment로 인코딩해 Markdown 조회 경로를 조립한다. */
    private URI pageMarkdownUri(String pageId) {
        return UriComponentsBuilder.fromUri(apiProperties.baseUri())
                .pathSegment("v1", "pages", pageId, "markdown")
                .build()
                .toUri();
    }

    /** base URI의 path와 무관하게 users/me 경로를 segment 단위로 조합한다. */
    private URI usersMeUri() {
        return UriComponentsBuilder.fromUri(apiProperties.baseUri())
                .pathSegment("v1", "users", "me")
                .build()
                .toUri();
    }

    /** bearer token은 반환값이나 로그가 아닌 외부 요청 헤더에만 설정한다. */
    private void applyHeaders(HttpHeaders headers, String accessToken) {
        headers.setBearerAuth(accessToken);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.set(NOTION_VERSION_HEADER, oauthProperties.apiVersion());
    }

    /** provider 성공 응답의 필수 bot 불변식을 내부 모델 생성 시점에 검증한다. */
    private NotionBotUser toBotUser(BotUserResponse response) {
        Objects.requireNonNull(response, "response");
        BotResponse bot = Objects.requireNonNull(response.bot(), "response.bot");
        return new NotionBotUser(
                response.id(),
                response.object(),
                response.type(),
                response.name(),
                response.avatarUrl(),
                bot.workspaceId(),
                bot.workspaceName()
        );
    }

    /** Search list 응답의 순서를 유지하며 페이지마다 공통 표시 정보 모델로 변환한다. */
    private NotionPageSearchResult toPageSearchResult(PageSearchResponse response) {
        Objects.requireNonNull(response, "response");
        List<NotionPageSummary> pages = new ArrayList<>();
        for (PageResponse page : Objects.requireNonNull(response.results(), "response.results")) {
            if (isGeneralPage(page)) {
                pages.add(toPageSummary(page));
            }
        }
        return new NotionPageSearchResult(pages, response.nextCursor());
    }

    /** Database/Data Source 행 Page를 문서 목록에서 제외한다. */
    private boolean isGeneralPage(PageResponse page) {
        ParentResponse parent = Objects.requireNonNull(page, "response.results.page").parent();
        return parent != null && ("workspace".equals(parent.type()) || "page_id".equals(parent.type()));
    }

    /** title 타입 속성의 모든 plain_text 조각을 원래 순서대로 결합하고 icon을 표시 문자열로 바꾼다. */
    private NotionPageSummary toPageSummary(PageResponse response) {
        Objects.requireNonNull(response, "response");
        PagePropertyResponse titleProperty = Objects.requireNonNull(response.properties(), "response.properties")
                .values().stream().filter(property -> "title".equals(property.type())).findFirst()
                .orElseThrow(() -> new NullPointerException("response.properties.title"));
        List<RichTextResponse> title = Objects.requireNonNull(titleProperty.title(), "response.properties.title.title");
        String titleText = title.stream()
                .filter(Objects::nonNull)
                .map(RichTextResponse::plainText)
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.joining());
        IconResponse icon = response.icon();
        return new NotionPageSummary(
                response.id(), titleText, response.url(), icon == null ? null : icon.displayValue(),
                response.lastEditedTime());
    }

    /** 고정 정의를 LinkedHashMap으로 바꿔 Notion 요청 JSON에서도 ADR 속성 순서를 유지한다. */
    private LinkedHashMap<String, Map<String, Object>> databaseProperties(
            List<NotionDatabasePropertyDefinition> definitions
    ) {
        LinkedHashMap<String, Map<String, Object>> properties = new LinkedHashMap<>();
        for (NotionDatabasePropertyDefinition definition : definitions) {
            properties.put(definition.name(), databaseProperty(definition));
        }
        return properties;
    }

    /** 유형별 Notion property object를 만들고 select 이외 유형에는 빈 설정 object만 넣는다. */
    private Map<String, Object> databaseProperty(NotionDatabasePropertyDefinition definition) {
        String type = databasePropertyType(definition.type());
        Map<String, Object> configuration = new LinkedHashMap<>();
        if (definition.type() == NotionDatabasePropertyType.SELECT) {
            configuration.put("options", definition.options().stream().map(DatabaseSelectOption::new).toList());
        } else if (definition.type() == NotionDatabasePropertyType.MULTI_SELECT) {
            configuration.put("options", List.of());
        }
        return Map.of(type, configuration);
    }

    /** domain enum을 Notion API가 요구하는 snake_case property discriminator로 변환한다. */
    private String databasePropertyType(NotionDatabasePropertyType type) {
        return switch (type) {
            case TITLE -> "title";
            case DATE -> "date";
            case PEOPLE -> "people";
            case SELECT -> "select";
            case MULTI_SELECT -> "multi_select";
            case CHECKBOX -> "checkbox";
            case CREATED_TIME -> "created_time";
            case LAST_EDITED_TIME -> "last_edited_time";
        };
    }

    /** create 응답은 id만 필수이며 URL과 Data Source는 후속 조회에서 수신한다. */
    private NotionDatabaseResource toCreatedDatabaseResource(DatabaseResponse response) {
        Objects.requireNonNull(response, "response");
        return new NotionDatabaseResource(requireNonBlank(response.id(), "response.id"), null, List.of());
    }

    /** 조회 응답은 저장할 id·URL과 하나 이상의 Data Source 식별자를 모두 검증한다. */
    private NotionDatabaseResource toRetrievedDatabaseResource(DatabaseResponse response) {
        Objects.requireNonNull(response, "response");
        List<DatabaseDataSourceResponse> dataSources = Objects.requireNonNull(response.dataSources(), "response.dataSources");
        if (dataSources.isEmpty()) {
            throw new NullPointerException("response.dataSources");
        }
        List<String> dataSourceIds = dataSources.stream()
                .map(DatabaseDataSourceResponse::id)
                .map(id -> requireNonBlank(id, "response.dataSources.id"))
                .toList();
        return new NotionDatabaseResource(
                requireNonBlank(response.id(), "response.id"), requireNonBlank(response.url(), "response.url"), dataSourceIds);
    }

    /** Page 생성 응답은 원본 이동에 필요한 id와 URL을 모두 요구한다. */
    private NotionCreatedPage toCreatedPage(CreatedPageResponse response) {
        Objects.requireNonNull(response, "response");
        return new NotionCreatedPage(
                requireNonBlank(response.id(), "response.id"),
                requireNonBlank(response.url(), "response.url"));
    }

    /** Markdown page title에는 provider가 요구하는 최소 text 구조만 쓴다. */
    private TitleProperty titleProperty(String title) {
        return new TitleProperty(List.of(new TitleText(new RichTextText(title))));
    }

    /** HTTP 상태와 무관한 provider body를 사용하지 않고 내부 처리 정책을 결정한다. */
    private NotionApiException failureFor(int status) {
        NotionApiFailure failure;
        if (status == 400) {
            failure = NotionApiFailure.BAD_REQUEST;
        } else if (status == 401) {
            failure = NotionApiFailure.UNAUTHORIZED;
        } else if (status == 403) {
            failure = NotionApiFailure.FORBIDDEN;
        } else if (status == 404) {
            failure = NotionApiFailure.NOT_FOUND;
        } else if (status == 409) {
            failure = NotionApiFailure.CONFLICT;
        } else if (status == 429) {
            failure = NotionApiFailure.RATE_LIMITED;
        } else if (status >= 500 && status <= 599) {
            failure = NotionApiFailure.PROVIDER_UNAVAILABLE;
        } else {
            failure = NotionApiFailure.UNKNOWN_PROVIDER_ERROR;
        }
        return new NotionApiException(failure);
    }

    /** Rate-limit 응답에서만 provider body 대신 검증된 Retry-After 헤더를 보존한다. */
    private NotionApiException failureFor(int status, HttpHeaders headers) {
        NotionApiException exception = failureFor(status);
        if (exception.failure() != NotionApiFailure.RATE_LIMITED) {
            return exception;
        }
        return new NotionApiException(NotionApiFailure.RATE_LIMITED, retryAfter(headers));
    }

    /** 양의 정수 초만 신뢰하고 HTTP-date나 잘못된 값은 provider 정보 없이 무시한다. */
    private Duration retryAfter(HttpHeaders headers) {
        String value = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null) {
            return null;
        }
        try {
            long seconds = Long.parseLong(value);
            return seconds > 0 ? Duration.ofSeconds(seconds) : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /** 빈 token이 Authorization header로 만들어지는 것을 호출 경계에서 차단한다. */
    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }

    /** 외부 users/me 성공 응답을 Client 밖으로 노출하지 않는 private DTO다. */
    private record BotUserResponse(
            String object,
            String id,
            String type,
            String name,
            @JsonProperty("avatar_url") String avatarUrl,
            BotResponse bot
    ) {
    }

    /** bot 전용 workspace 필드를 공식 중첩 응답 구조 그대로 수신한다. */
    private record BotResponse(
            @JsonProperty("workspace_id") String workspaceId,
            @JsonProperty("workspace_name") String workspaceName
    ) {
    }

    /** Search 요청에서 Page 객체만 선택할 때 사용하는 Notion filter 구조다. */
    private record PageFilter(String property, String value) {
    }

    private record PageSort(String direction, String timestamp) {
    }

    /** Notion Search 요청 본문을 API의 snake_case 계약에 맞춰 직렬화한다. */
    private record PageSearchRequest(PageFilter filter, PageSort sort,
                                     @JsonProperty("start_cursor") @JsonInclude(JsonInclude.Include.NON_NULL)
                                     String startCursor,
                                     @JsonProperty("page_size") int pageSize) {
    }

    /** Notion Search list 응답의 페이지 배열과 다음 cursor만 Client 경계에서 읽는다. */
    private record PageSearchResponse(List<PageResponse> results, @JsonProperty("next_cursor") String nextCursor) {
    }

    /** Notion Page 응답 중 팀 문서 선택 화면에 표시할 원본 필드만 보존한다. */
    private record PageResponse(String id, String url, @JsonProperty("last_edited_time") String lastEditedTime,
                                IconResponse icon, ParentResponse parent,
                                Map<String, PagePropertyResponse> properties) {
    }

    private record ParentResponse(
            String type,
            @JsonProperty("page_id") String pageId,
            @JsonProperty("database_id") String databaseId,
            @JsonProperty("data_source_id") String dataSourceId) {
    }

    /** Markdown 조회 응답에서 공개 계층에 필요한 원문 하나만 역직렬화한다. */
    private record PageMarkdownResponse(String markdown) {
    }

    /** title property를 type으로 구분해 이름이 변경돼도 제목을 찾을 수 있게 한다. */
    private record PagePropertyResponse(String type, List<RichTextResponse> title) {
    }

    /** title 배열의 사용자 표시용 plain_text만 읽는 최소 rich text DTO다. */
    private record RichTextResponse(@JsonProperty("plain_text") String plainText) {
    }

    /** icon 종류 discriminator와 종류별 payload를 받아 공개 응답에 사용할 문자열 하나로 평탄화한다. */
    private record IconResponse(
            String type,
            String emoji,
            IconUrlResponse file,
            IconUrlResponse external,
            @JsonProperty("custom_emoji") IconUrlResponse customEmoji
    ) {
        /** emoji는 문자, URL 기반 icon은 해당 URL을 반환하며 알 수 없는 형식은 표시 없음으로 처리한다. */
        private String displayValue() {
            if ("emoji".equals(type)) {
                return emoji;
            }
            IconUrlResponse urlResponse = switch (type) {
                case "file" -> file;
                case "external" -> external;
                case "custom_emoji" -> customEmoji;
                default -> null;
            };
            return urlResponse == null ? null : urlResponse.url();
        }
    }

    /** file·external·custom_emoji가 공통으로 제공하는 URL 필드만 수신한다. */
    private record IconUrlResponse(String url) {
    }

    /** Database 생성 요청에서 선택한 기존 Page를 부모로 지정하는 Notion 구조다. */
    private record DatabaseParent(String type, @JsonProperty("page_id") String pageId) {
    }

    /** Database 제목 rich text 배열의 최소 text object다. */
    private record DatabaseTitle(String type, DatabaseTitleText text) {
    }

    /** Database 제목 text object의 사용자 표시 문자열이다. */
    private record DatabaseTitleText(String content) {
    }

    /** Notion 2026 Database 생성 시 최초 Data Source 속성을 담는 구조다. */
    private record InitialDataSource(Map<String, Map<String, Object>> properties) {
    }

    /** Database 생성 요청의 부모·제목·초기 Data Source를 provider 계약대로 묶는다. */
    private record CreateDatabaseRequest(DatabaseParent parent, List<DatabaseTitle> title,
                                         @JsonProperty("initial_data_source") InitialDataSource initialDataSource) {
    }

    /** select와 multi_select options 배열에 전송하는 최소 표시 이름 object다. */
    private record DatabaseSelectOption(String name) {
    }

    /** 생성·조회 Database 응답에서 이 작업이 소비하는 식별 필드만 수신한다. */
    private record DatabaseResponse(String id, String url,
                                    @JsonProperty("data_sources") List<DatabaseDataSourceResponse> dataSources) {
    }

    /** Database 응답의 초기 Data Source 식별자를 읽기 위한 최소 object다. */
    private record DatabaseDataSourceResponse(String id) {
    }

    /** Page 생성 요청에서 활성 Data Source를 부모로 지정하는 Notion 구조다. */
    private record PageParent(String type, @JsonProperty("data_source_id") String dataSourceId) {
    }

    /** Page title property에 들어갈 title text 배열 wrapper다. */
    private record TitleProperty(List<TitleText> title) {
    }

    /** Markdown page title은 추가 discriminator 없이 text payload만 전송한다. */
    private record TitleText(RichTextText text) {
    }

    /** rich text의 실제 문자열 payload다. */
    private record RichTextText(String content) {
    }

    /** Page 생성 요청의 부모·제목 속성·원문 Markdown을 provider 계약대로 묶는다. */
    private record CreatePageRequest(
            PageParent parent,
            Map<String, TitleProperty> properties,
            String markdown
    ) {
    }

    /** 생성된 Page 응답에서 외부 식별자와 원본 URL만 수신한다. */
    private record CreatedPageResponse(String id, String url) {
    }
}
