package com.sixmen.backend.integration.notion.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Spring RestClient로 Notion access token revoke endpoint를 호출한다. */
public final class RestClientNotionTokenRevokeClient implements NotionTokenRevokeClient {

    private static final String NOTION_VERSION_HEADER = "Notion-Version";

    private final RestClient restClient;
    private final NotionOAuthProperties properties;

    /** 공통 timeout이 적용된 HTTP 실행기와 검증된 OAuth 설정을 주입받는다. */
    public RestClientNotionTokenRevokeClient(RestClient restClient, NotionOAuthProperties properties) {
        this.restClient = Objects.requireNonNull(restClient, "restClient");
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    /** Notion 요구사항에 따라 Basic 인증과 JSON token body로 revoke를 요청한다. */
    @Override
    public void revoke(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new IllegalArgumentException("accessToken은 비어 있을 수 없습니다.");
        }
        try {
            ResponseEntity<RevokeResponse> response = restClient.post()
                    .uri(properties.revokeUri())
                    .headers(this::applyHeaders)
                    .body(new RevokeRequest(accessToken))
                    .retrieve()
                    .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                        throw failureFor(providerResponse.getStatusCode().value());
                    })
                    .toEntity(RevokeResponse.class);
            validateSuccessResponse(response);
        } catch (NotionTokenRevokeException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new NotionTokenRevokeException(NotionTokenRevokeFailure.NETWORK_ERROR);
        } catch (RestClientException | IllegalArgumentException | NullPointerException exception) {
            throw new NotionTokenRevokeException(NotionTokenRevokeFailure.INVALID_RESPONSE);
        }
    }

    /** Basic header와 client secret은 RestClient 내부 요청에만 설정해 로그 노출을 피한다. */
    private void applyHeaders(HttpHeaders headers) {
        headers.setBasicAuth(properties.clientId(), properties.clientSecret());
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.set(NOTION_VERSION_HEADER, properties.apiVersion());
    }

    /** provider body를 읽지 않고 HTTP 상태만으로 연결 해제 후속 처리를 분류한다. */
    private NotionTokenRevokeException failureFor(int status) {
        NotionTokenRevokeFailure failure;
        if (status == 400) {
            failure = NotionTokenRevokeFailure.UNKNOWN_PROVIDER_ERROR;
        } else if (status == 401 || status == 403) {
            failure = NotionTokenRevokeFailure.CLIENT_AUTHENTICATION_FAILED;
        } else if (status == 429) {
            failure = NotionTokenRevokeFailure.RATE_LIMITED;
        } else if (status >= 500 && status <= 599) {
            failure = NotionTokenRevokeFailure.PROVIDER_UNAVAILABLE;
        } else {
            failure = NotionTokenRevokeFailure.UNKNOWN_PROVIDER_ERROR;
        }
        return new NotionTokenRevokeException(failure);
    }

    /**
     * revoke는 성공 status만으로 local row 삭제를 결정하면 안 된다. Notion이 발급한 request_id가
     * 유효한 UUID인지 확인해 provider 계약이 깨진 응답 또는 200 이외의 2xx를 보수적으로 실패 처리한다.
     */
    private static void validateSuccessResponse(ResponseEntity<RevokeResponse> response) {
        if (response == null
                || response.getStatusCode().value() != HttpStatus.OK.value()
                || response.getBody() == null
                || !isCanonicalUuid(response.getBody().requestId())) {
            throw new NotionTokenRevokeException(NotionTokenRevokeFailure.INVALID_RESPONSE);
        }
    }

    /** UUID 파서는 축약형도 수용할 수 있어, provider가 보내야 할 표준 UUID 문자열과 다시 비교한다. */
    private static boolean isCanonicalUuid(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            return UUID.fromString(value).toString().equalsIgnoreCase(value);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    /** record 기본 문자열이 token을 출력하지 않도록 명시적으로 마스킹한다. */
    private record RevokeRequest(@JsonProperty("token") String token) {
        @Override
        public String toString() {
            return "RevokeRequest[token=***]";
        }
    }

    /** provider 응답 전체를 외부 계층으로 넘기지 않고 감사용 request_id만 소비하는 private DTO다. */
    private record RevokeResponse(@JsonProperty("request_id") String requestId) {
    }
}
