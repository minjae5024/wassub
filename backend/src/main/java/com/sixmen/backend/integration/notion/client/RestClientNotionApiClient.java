package com.sixmen.backend.integration.notion.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.sixmen.backend.integration.notion.config.NotionApiProperties;
import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.net.URI;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

/** Spring RestClient로 현재 access token의 Notion bot 정보를 조회한다. */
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
}
