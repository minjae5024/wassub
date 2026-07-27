package com.sixmen.backend.integration.notion.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.net.URI;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Spring RestClient로 Notion authorization code를 token 결과로 교환한다. */
public final class RestClientNotionTokenClient implements NotionTokenClient {

    private static final String NOTION_VERSION_HEADER = "Notion-Version";

    private final RestClient restClient;
    private final NotionOAuthProperties properties;

    /** 외부 HTTP 실행기와 검증된 Notion OAuth 설정을 주입받는다. */
    public RestClientNotionTokenClient(RestClient restClient, NotionOAuthProperties properties) {
        this.restClient = Objects.requireNonNull(restClient, "restClient");
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    /**
     * authorization code를 HTTP Basic 인증으로 Notion token endpoint에 교환한다.
     * code, Basic 헤더와 token은 로깅하지 않으며 외부 오류 body도 예외 메시지로 복사하지 않는다.
     */
    @Override
    public NotionTokenExchangeResult exchangeAuthorizationCode(String authorizationCode) {
        if (authorizationCode == null || authorizationCode.isBlank()) {
            throw new IllegalArgumentException("authorizationCode는 비어 있을 수 없습니다.");
        }

        TokenResponse response;
        try {
            response = restClient.post()
                    .uri(properties.tokenUri())
                    .headers(headers -> applyHeaders(headers))
                    .body(new AuthorizationCodeRequest(
                            "authorization_code",
                            authorizationCode,
                            properties.redirectUri()
                    ))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw exchangeExceptionFor(providerResponse.getStatusCode().value());
                    })
                    .body(TokenResponse.class);
        } catch (NotionTokenExchangeException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new NotionTokenExchangeException(failure("NETWORK_ERROR"), exception);
        } catch (RestClientException exception) {
            throw new NotionTokenExchangeException(failure("INVALID_RESPONSE"), exception);
        }

        return toResult(response);
    }

    /** 민감한 Basic 자격 증명을 반환값이나 로그로 만들지 않고 요청 헤더에만 설정한다. */
    private void applyHeaders(HttpHeaders headers) {
        headers.setBasicAuth(properties.clientId(), properties.clientSecret());
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        headers.set(NOTION_VERSION_HEADER, properties.apiVersion());
    }

    /** 2xx 응답의 필수 구조를 검증하면서 외부 DTO를 내부 결과 모델로 변환한다. */
    private NotionTokenExchangeResult toResult(TokenResponse response) {
        try {
            Objects.requireNonNull(response, "response");
            Objects.requireNonNull(response.owner(), "owner");
            Objects.requireNonNull(response.owner().user(), "owner.user");
            requireNonBlank(response.requestId(), "requestId");
            NotionOwnerInfo owner = new NotionOwnerInfo(
                    response.owner().type(),
                    response.owner().user().id()
            );
            return new NotionTokenExchangeResult(
                    response.accessToken(),
                    response.tokenType(),
                    response.refreshToken(),
                    response.botId(),
                    response.workspaceId(),
                    response.workspaceName(),
                    response.workspaceIcon(),
                    owner,
                    response.duplicatedTemplateId()
            );
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new NotionTokenExchangeException(failure("INVALID_RESPONSE"), exception);
        }
    }

    /** HTTP 상태만 사용해 내부 실패 유형을 결정하며 외부 오류 body와 code는 신뢰하지 않는다. */
    private NotionTokenExchangeException exchangeExceptionFor(int status) {
        String code;
        if (status == 400) {
            code = "AUTHORIZATION_CODE_REJECTED";
        } else if (status == 401 || status == 403) {
            code = "CLIENT_AUTHENTICATION_FAILED";
        } else if (status == 429) {
            code = "RATE_LIMITED";
        } else if (status >= 500 && status <= 599) {
            code = "PROVIDER_UNAVAILABLE";
        } else {
            code = "UNKNOWN_PROVIDER_ERROR";
        }
        return new NotionTokenExchangeException(new NotionTokenExchangeFailure(status, code));
    }

    private NotionTokenExchangeFailure failure(String code) {
        return new NotionTokenExchangeFailure(500, code);
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }

    /** 외부 요청 JSON 구조가 Client 구현 밖으로 새지 않도록 private DTO로 제한한다. */
    private record AuthorizationCodeRequest(
            @JsonProperty("grant_type") String grantType,
            String code,
            @JsonProperty("redirect_uri") URI redirectUri
    ) {
        /** record 기본 문자열이 일회용 authorization code를 출력하지 않도록 마스킹한다. */
        @Override
        public String toString() {
            return "AuthorizationCodeRequest[grantType=" + grantType
                    + ", code=***, redirectUri=" + redirectUri + "]";
        }
    }

    /** 외부 성공 응답은 저장 모델과 분리해 API 필드 변경의 영향을 Client 내부에 가둔다. */
    private record TokenResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("refresh_token") String refreshToken,
            @JsonProperty("token_type") String tokenType,
            @JsonProperty("bot_id") String botId,
            @JsonProperty("workspace_id") String workspaceId,
            @JsonProperty("workspace_name") String workspaceName,
            @JsonProperty("workspace_icon") String workspaceIcon,
            OwnerResponse owner,
            @JsonProperty("duplicated_template_id") String duplicatedTemplateId,
            @JsonProperty("request_id") String requestId
    ) {
        /** 외부 응답 DTO가 디버깅 문자열로 사용돼도 token 원문을 출력하지 않는다. */
        @Override
        public String toString() {
            return "TokenResponse[accessToken=***, refreshToken=***, tokenType=" + tokenType
                    + ", botId=" + botId + ", workspaceId=" + workspaceId
                    + ", workspaceName=" + workspaceName + ", workspaceIcon=" + workspaceIcon
                    + ", owner=" + owner + ", duplicatedTemplateId=" + duplicatedTemplateId
                    + ", requestId=" + requestId + "]";
        }
    }

    private record OwnerResponse(String type, UserResponse user) {
    }

    private record UserResponse(String id) {
    }
}
