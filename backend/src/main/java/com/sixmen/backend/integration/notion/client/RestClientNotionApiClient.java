package com.sixmen.backend.integration.notion.client;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.sixmen.backend.integration.notion.config.NotionApiProperties;
import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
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
                        throw failureFor(providerResponse.getStatusCode().value());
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
    @Override
    public NotionPageSearchResult searchPages(String accessToken, String query, String startCursor, int pageSize) {
        requireNonBlank(accessToken, "accessToken");
        try {
            PageSearchResponse response = restClient.post()
                    .uri(searchUri())
                    .headers(headers -> applyHeaders(headers, accessToken))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new PageSearchRequest(query, new PageFilter("object", "page"), startCursor, pageSize))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw failureFor(providerResponse.getStatusCode().value());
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
                        throw failureFor(providerResponse.getStatusCode().value());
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

    /** Search endpoint는 POST body에 filter와 cursor를 받으므로 고정 경로만 별도로 조립한다. */
    private URI searchUri() {
        return UriComponentsBuilder.fromUri(apiProperties.baseUri()).pathSegment("v1", "search").build().toUri();
    }

    /** provider page ID를 단일 segment로 인코딩해 예약 문자가 URL 구조를 바꾸지 못하게 한다. */
    private URI pageUri(String pageId) {
        return UriComponentsBuilder.fromUri(apiProperties.baseUri()).pathSegment("v1", "pages", pageId).build().toUri();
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
            pages.add(toPageSummary(page));
        }
        return new NotionPageSearchResult(pages, response.nextCursor());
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

    /** HTTP 상태와 무관한 provider body를 사용하지 않고 내부 처리 정책을 결정한다. */
    private NotionApiException failureFor(int status) {
        NotionApiFailure failure;
        if (status == 401) {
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

    /** Notion Search 요청 본문을 API의 snake_case 계약에 맞춰 직렬화한다. */
    private record PageSearchRequest(String query, PageFilter filter,
                                     @JsonProperty("start_cursor") @JsonInclude(JsonInclude.Include.NON_NULL)
                                     String startCursor,
                                     @JsonProperty("page_size") int pageSize) {
    }

    /** Notion Search list 응답의 페이지 배열과 다음 cursor만 Client 경계에서 읽는다. */
    private record PageSearchResponse(List<PageResponse> results, @JsonProperty("next_cursor") String nextCursor) {
    }

    /** Notion Page 응답 중 팀 문서 선택 화면에 표시할 원본 필드만 보존한다. */
    private record PageResponse(String id, String url, @JsonProperty("last_edited_time") String lastEditedTime,
                                IconResponse icon, Map<String, PagePropertyResponse> properties) {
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
}
