package com.sixmen.backend.integration.gitlab.client;

import java.util.Objects;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.sixmen.backend.integration.gitlab.exception.GitLabIntegrationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

@Component
public class GitLabApiClient {
    private final RestClient apiClient;
    private final RestClient tokenClient;
    private final String clientId;
    private final String clientSecret;

    public GitLabApiClient(RestClient.Builder builder,
                           @Value("${integration.gitlab.api-base-url}") String apiBaseUrl,
                           @Value("${integration.gitlab.token-uri}") String tokenUri,
                           @Value("${integration.gitlab.client-id}") String clientId,
                           @Value("${integration.gitlab.client-secret}") String clientSecret) {
        this.apiClient = builder.clone().baseUrl(apiBaseUrl).build();
        this.tokenClient = builder.clone().baseUrl(tokenUri).build();
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public GitLabUser findCurrentUser(String accessToken) {
        try {
            GitLabUser user = apiClient.get().uri("/user")
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve().body(GitLabUser.class);
            if (user == null || user.id() <= 0) throw new GitLabIntegrationException("GitLab user response is invalid");
            return user;
        } catch (GitLabIntegrationException e) { throw e; }
        catch (RuntimeException e) { throw new GitLabIntegrationException("GitLab user lookup failed", e); }
    }

    public GitLabTokenResponse exchangeRefreshToken(String refreshToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token"); form.add("refresh_token", refreshToken);
        form.add("client_id", clientId); form.add("client_secret", clientSecret);
        try {
            GitLabTokenResponse response = tokenClient.post().contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().body(GitLabTokenResponse.class);
            if (response == null || isBlank(response.accessToken()) || isBlank(response.refreshToken())) {
                throw new GitLabIntegrationException("GitLab token response is invalid");
            }
            return response;
        } catch (GitLabIntegrationException e) { throw e; }
        catch (RuntimeException e) { throw new GitLabIntegrationException("GitLab token refresh failed", e); }
    }

    private boolean isBlank(String value) { return Objects.isNull(value) || value.isBlank(); }
    public record GitLabUser(long id, String username) {}
    public record GitLabTokenResponse(@JsonProperty("access_token") String accessToken,
                                      @JsonProperty("refresh_token") String refreshToken,
                                      @JsonProperty("token_type") String tokenType,
                                      @JsonProperty("expires_in") long expiresIn,
                                      @JsonProperty("scope") String scope) {}
}
