package com.sixmen.backend.integration.jira.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.jira.client.dto.JiraAccessibleResource;
import com.sixmen.backend.integration.jira.client.dto.JiraTokenResponse;
import com.sixmen.backend.integration.jira.config.JiraProperties;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * A5 — Atlassian 인증 서버 호출.
 *
 * <p>실제 네트워크 없이 요청 형태(경로·본문)와 응답 매핑(snake_case), 오류 변환을 확인한다.
 */
class JiraAuthClientTest {

    private static final JiraProperties PROPERTIES = new JiraProperties(
            "https://auth.atlassian.com",
            "https://api.atlassian.com",
            "test-client-id",
            "test-client-secret",
            "http://localhost:8080/api/jira/oauth/callback",
            "http://localhost:3000/dashboard",
            "http://localhost:3000/dashboard?jira=failed",
            "read:jira-work offline_access",
            null
    );

    private MockRestServiceServer authServer;
    private MockRestServiceServer apiServer;
    private JiraAuthClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder authBuilder = RestClient.builder().baseUrl(PROPERTIES.authBaseUrl());
        RestClient.Builder apiBuilder = RestClient.builder().baseUrl(PROPERTIES.apiBaseUrl());
        authServer = MockRestServiceServer.bindTo(authBuilder).build();
        apiServer = MockRestServiceServer.bindTo(apiBuilder).build();
        client = new JiraAuthClient(authBuilder.build(), apiBuilder.build(), PROPERTIES);
    }

    @Test
    @DisplayName("code 교환 요청은 authorization_code 그랜트로 나가고 응답이 매핑된다")
    void exchangesCode() {
        authServer.expect(requestTo("https://auth.atlassian.com/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.grant_type").value("authorization_code"))
                .andExpect(jsonPath("$.code").value("code-1"))
                .andExpect(jsonPath("$.client_id").value("test-client-id"))
                // redirect_uri가 authorize 요청과 다르면 Atlassian이 invalid_grant를 반환한다.
                .andExpect(jsonPath("$.redirect_uri")
                        .value("http://localhost:8080/api/jira/oauth/callback"))
                .andRespond(withSuccess("""
                        {
                          "access_token": "access-1",
                          "refresh_token": "refresh-1",
                          "expires_in": 3600,
                          "scope": "read:jira-work offline_access",
                          "token_type": "Bearer"
                        }
                        """, MediaType.APPLICATION_JSON));

        JiraTokenResponse response = client.exchangeCode("code-1");

        assertThat(response.accessToken()).isEqualTo("access-1");
        assertThat(response.refreshToken()).isEqualTo("refresh-1");
        assertThat(response.expiresIn()).isEqualTo(3600L);
        authServer.verify();
    }

    @Test
    @DisplayName("갱신 요청은 refresh_token 그랜트로 나간다")
    void refreshesToken() {
        authServer.expect(requestTo("https://auth.atlassian.com/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.grant_type").value("refresh_token"))
                .andExpect(jsonPath("$.refresh_token").value("refresh-1"))
                .andRespond(withSuccess("""
                        { "access_token": "access-2", "refresh_token": "refresh-2", "expires_in": 3600 }
                        """, MediaType.APPLICATION_JSON));

        JiraTokenResponse response = client.refresh("refresh-1");

        assertThat(response.accessToken()).isEqualTo("access-2");
        assertThat(response.refreshToken()).isEqualTo("refresh-2");
        authServer.verify();
    }

    @Test
    @DisplayName("알 수 없는 응답 필드가 있어도 파싱에 실패하지 않는다")
    void ignoresUnknownFields() {
        authServer.expect(requestTo("https://auth.atlassian.com/oauth/token"))
                .andRespond(withSuccess("""
                        { "access_token": "access-1", "expires_in": 3600, "some_new_field": "x" }
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.refresh("refresh-1").accessToken()).isEqualTo("access-1");
    }

    @Test
    @DisplayName("토큰 응답에 access_token이 없으면 502로 처리한다")
    void failsWhenAccessTokenMissing() {
        authServer.expect(requestTo("https://auth.atlassian.com/oauth/token"))
                .andRespond(withSuccess("{ \"error\": \"invalid_grant\" }", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.exchangeCode("code-1"))
                .isInstanceOf(JiraApiException.class)
                .satisfies(e -> assertThat(((JiraApiException) e).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    @Test
    @DisplayName("토큰 요청이 4xx면 502로 변환하고 내부 응답 본문을 메시지에 담지 않는다")
    void mapsTokenErrorToBadGateway() {
        authServer.expect(requestTo("https://auth.atlassian.com/oauth/token"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{ \"error\": \"invalid_grant\", \"error_description\": \"내부 정보\" }"));

        assertThatThrownBy(() -> client.exchangeCode("code-1"))
                .isInstanceOf(JiraApiException.class)
                .hasMessage("Jira 인증에 실패했습니다.")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("내부 정보"));
    }

    @Test
    @DisplayName("accessible-resources는 Bearer 토큰을 싣고 목록을 매핑한다")
    void fetchesAccessibleResources() {
        apiServer.expect(requestTo("https://api.atlassian.com/oauth/token/accessible-resources"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer access-1"))
                .andRespond(withSuccess("""
                        [{
                          "id": "cloud-1",
                          "url": "https://example.atlassian.net",
                          "name": "example",
                          "scopes": ["read:jira-work"]
                        }]
                        """, MediaType.APPLICATION_JSON));

        List<JiraAccessibleResource> resources = client.accessibleResources("access-1");

        assertThat(resources).hasSize(1);
        assertThat(resources.getFirst().id()).isEqualTo("cloud-1");
        assertThat(resources.getFirst().url()).isEqualTo("https://example.atlassian.net");
        apiServer.verify();
    }

    @Test
    @DisplayName("accessible-resources가 5xx면 503으로 변환한다")
    void mapsResourceErrorToUnavailable() {
        apiServer.expect(requestTo("https://api.atlassian.com/oauth/token/accessible-resources"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.accessibleResources("access-1"))
                .isInstanceOf(JiraApiException.class)
                .satisfies(e -> assertThat(((JiraApiException) e).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
