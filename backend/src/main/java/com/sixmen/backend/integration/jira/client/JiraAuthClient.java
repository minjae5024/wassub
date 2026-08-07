package com.sixmen.backend.integration.jira.client;

import com.sixmen.backend.integration.jira.client.dto.JiraAccessibleResource;
import com.sixmen.backend.integration.jira.client.dto.JiraTokenResponse;
import com.sixmen.backend.integration.jira.config.JiraProperties;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Atlassian 인증 서버 호출 (토큰 발급·갱신, 접근 가능 사이트 조회).
 *
 * <p>토큰 값은 로그에 남기지 않는다. 실패 시에도 상태코드만 기록한다.
 */
@Slf4j
@Component
public class JiraAuthClient {

    private static final String TOKEN_PATH = "/oauth/token";
    private static final String ACCESSIBLE_RESOURCES_PATH = "/oauth/token/accessible-resources";

    private final RestClient authRestClient;
    private final RestClient apiRestClient;
    private final JiraProperties properties;

    public JiraAuthClient(
            @Qualifier("jiraAuthRestClient") RestClient authRestClient,
            @Qualifier("jiraApiRestClient") RestClient apiRestClient,
            JiraProperties properties
    ) {
        this.authRestClient = authRestClient;
        this.apiRestClient = apiRestClient;
        this.properties = properties;
    }

    /**
     * authorization code를 토큰으로 교환한다.
     *
     * <p>{@code redirect_uri}는 authorize 요청에 쓴 값과 완전히 동일해야 한다. 다르면 Atlassian이
     * {@code invalid_grant}를 반환한다.
     */
    public JiraTokenResponse exchangeCode(String code) {
        Map<String, String> body = Map.of(
                "grant_type", "authorization_code",
                "client_id", properties.clientId(),
                "client_secret", properties.clientSecret(),
                "code", code,
                "redirect_uri", properties.redirectUri()
        );
        return postToken(body, "authorization_code");
    }

    /**
     * refresh token으로 access token을 재발급한다.
     *
     * <p>응답의 refresh token은 <b>새 값</b>이다(회전식). 호출부가 반드시 덮어써야 한다.
     */
    public JiraTokenResponse refresh(String refreshToken) {
        Map<String, String> body = Map.of(
                "grant_type", "refresh_token",
                "client_id", properties.clientId(),
                "client_secret", properties.clientSecret(),
                "refresh_token", refreshToken
        );
        return postToken(body, "refresh_token");
    }

    /**
     * 토큰으로 접근 가능한 Atlassian 사이트 목록. 여기서 cloudId와 사이트 URL을 얻는다.
     */
    public List<JiraAccessibleResource> accessibleResources(String accessToken) {
        try {
            List<JiraAccessibleResource> resources = apiRestClient.get()
                    .uri(ACCESSIBLE_RESOURCES_PATH)
                    .header("Authorization", "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });
            return resources == null ? List.of() : resources;
        } catch (RestClientException e) {
            log.error("Jira accessible-resources 조회 실패", e);
            throw JiraApiException.unavailable(e);
        }
    }

    private JiraTokenResponse postToken(Map<String, String> body, String grantType) {
        try {
            JiraTokenResponse response = authRestClient.post()
                    .uri(TOKEN_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JiraTokenResponse.class);

            if (response == null || response.accessToken() == null) {
                throw new JiraApiException(HttpStatus.BAD_GATEWAY, "Jira 토큰 응답이 올바르지 않습니다.");
            }
            return response;
        } catch (JiraApiException e) {
            throw e;
        } catch (RestClientException e) {
            // 본문에 client_secret·code가 섞일 수 있어 예외 메시지를 그대로 남기지 않는다.
            log.error("Jira 토큰 요청 실패: grantType={}", grantType, e);
            throw new JiraApiException(HttpStatus.BAD_GATEWAY, "Jira 인증에 실패했습니다.", e);
        }
    }
}
