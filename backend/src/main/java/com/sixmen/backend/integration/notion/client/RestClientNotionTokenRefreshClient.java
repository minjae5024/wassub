package com.sixmen.backend.integration.notion.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Spring RestClient로 Notion refresh token grant를 호출한다. */
public final class RestClientNotionTokenRefreshClient implements NotionTokenRefreshClient {

    private static final String NOTION_VERSION_HEADER = "Notion-Version";

    private final RestClient restClient;
    private final NotionOAuthProperties properties;

    public RestClientNotionTokenRefreshClient(RestClient restClient, NotionOAuthProperties properties) {
        this.restClient = Objects.requireNonNull(restClient, "restClient");
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    /** refresh token을 요청 body에서만 사용하고 외부 오류 원문은 안전한 내부 분류로 변환한다. */
    @Override
    public NotionTokenRefreshResult refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new IllegalArgumentException("refreshToken은 비어 있을 수 없습니다.");
        }
        try {
            RefreshResponse response = restClient.post()
                    .uri(properties.tokenUri())
                    .headers(this::applyHeaders)
                    .body(new RefreshRequest("refresh_token", refreshToken))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw failureFor(providerResponse.getStatusCode().value());
                    })
                    .body(RefreshResponse.class);
            Objects.requireNonNull(response, "response");
            return new NotionTokenRefreshResult(
                    response.accessToken(), response.tokenType(), response.refreshToken());
        } catch (NotionTokenRefreshException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new NotionTokenRefreshException(NotionTokenRefreshFailure.NETWORK_ERROR, exception);
        } catch (RestClientException | NullPointerException | IllegalArgumentException exception) {
            throw new NotionTokenRefreshException(NotionTokenRefreshFailure.INVALID_RESPONSE, exception);
        }
    }

    /** Basic 자격 증명과 API version을 반환값 없이 요청 헤더에 직접 설정한다. */
    private void applyHeaders(HttpHeaders headers) {
        headers.setBasicAuth(properties.clientId(), properties.clientSecret());
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.set(NOTION_VERSION_HEADER, properties.apiVersion());
    }

    /** HTTP 상태만으로 후속 재인증 또는 일시 실패 정책을 결정한다. */
    private NotionTokenRefreshException failureFor(int status) {
        NotionTokenRefreshFailure failure;
        if (status == 400 || status == 401 || status == 403) {
            failure = NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED;
        } else if (status == 429) {
            failure = NotionTokenRefreshFailure.RATE_LIMITED;
        } else if (status >= 500 && status <= 599) {
            failure = NotionTokenRefreshFailure.PROVIDER_UNAVAILABLE;
        } else {
            failure = NotionTokenRefreshFailure.UNKNOWN_PROVIDER_ERROR;
        }
        return new NotionTokenRefreshException(failure);
    }

    /** 요청 DTO의 기본 문자열 표현을 막아 refresh token 노출을 차단한다. */
    private record RefreshRequest(
            @JsonProperty("grant_type") String grantType,
            @JsonProperty("refresh_token") String refreshToken
    ) {
        @Override
        public String toString() {
            return "RefreshRequest[grantType=" + grantType + ", refreshToken=***]";
        }
    }

    /** 성공 응답 DTO도 token을 마스킹해 디버깅 경로의 노출을 차단한다. */
    private record RefreshResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("token_type") String tokenType,
            @JsonProperty("refresh_token") String refreshToken
    ) {
        @Override
        public String toString() {
            return "RefreshResponse[accessToken=***, tokenType=" + tokenType + ", refreshToken=***]";
        }
    }
}
