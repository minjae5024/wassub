package com.sixmen.backend.integration.gitlab.client;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.sixmen.backend.integration.gitlab.exception.GitLabIntegrationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Slf4j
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
        org.springframework.http.client.SimpleClientHttpRequestFactory requestFactory =
                new org.springframework.http.client.SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(10000);
        requestFactory.setReadTimeout(30000);

        this.apiClient = builder.clone().requestFactory(requestFactory).baseUrl(apiBaseUrl).build();
        this.tokenClient = builder.clone().requestFactory(requestFactory).baseUrl(tokenUri).build();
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

    public List<GitLabProject> findMaintainerProjects(String accessToken) {
        try {
            List<GitLabProject> projects = apiClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/projects")
                            .queryParam("membership", true)
                            .queryParam("archived", false)
                            .queryParam("min_access_level", 40)
                            .queryParam("order_by", "last_activity_at")
                            .queryParam("sort", "desc")
                            .queryParam("per_page", 50)
                            .build())
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve().body(new org.springframework.core.ParameterizedTypeReference<List<GitLabProject>>() {});
            if (projects == null) throw new GitLabIntegrationException("GitLab project list response is invalid");
            return projects;
        } catch (GitLabIntegrationException e) { throw e; }
        catch (RuntimeException e) { throw new GitLabIntegrationException("GitLab project list lookup failed", e); }
    }

    public GitLabProject findProject(String accessToken, long projectId) {
        try {
            GitLabProject project = apiClient.get().uri("/projects/{projectId}", projectId)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve().body(GitLabProject.class);
            if (project == null || project.id() <= 0) throw new GitLabIntegrationException("GitLab project response is invalid");
            return project;
        } catch (GitLabIntegrationException e) { throw e; }
        catch (RuntimeException e) { throw new GitLabIntegrationException("GitLab project lookup failed", e); }
    }

    public List<GitLabProjectMember> findProjectMembers(String accessToken, long projectId) {
        try {
            List<GitLabProjectMember> members = apiClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/projects/{projectId}/members")
                            .queryParam("per_page", 100)
                            .build(projectId))
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve().body(new org.springframework.core.ParameterizedTypeReference<List<GitLabProjectMember>>() {});
            if (members == null) throw new GitLabIntegrationException("GitLab project member response is invalid");
            return members;
        } catch (GitLabIntegrationException e) { throw e; }
        catch (RuntimeException e) { throw new GitLabIntegrationException("GitLab project member lookup failed", e); }
    }

    public GitLabProjectAccessToken createProjectAccessToken(String accessToken, long projectId, String name,
                                                            List<String> scopes, int accessLevel, LocalDate expiresAt) {
        try {
            GitLabProjectAccessToken token = apiClient.post()
                    .uri("/projects/{projectId}/access_tokens", projectId)
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new CreateProjectAccessTokenRequest(name, scopes, accessLevel, expiresAt.toString()))
                    .retrieve().body(GitLabProjectAccessToken.class);
            if (token == null || token.id() <= 0 || isBlank(token.token())) {
                throw new GitLabIntegrationException("GitLab project access token response is invalid");
            }
            return token;
        } catch (GitLabIntegrationException e) { throw e; }
        catch (RuntimeException e) { throw new GitLabIntegrationException("GitLab project access token creation failed", e); }
    }

    // Why: /access_tokens/self/rotate는 요청에 사용한 토큰 자신을 회전시키므로 token_id가 필요 없다.
    // 발급 시 scope에 self_rotate(또는 api)가 포함되어 있어야 한다.
    public GitLabProjectAccessToken rotateProjectAccessToken(String accessToken, long projectId, LocalDate expiresAt) {
        try {
            GitLabProjectAccessToken token = apiClient.post()
                    .uri("/projects/{projectId}/access_tokens/self/rotate", projectId)
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new RotateProjectAccessTokenRequest(expiresAt.toString()))
                    .retrieve().body(GitLabProjectAccessToken.class);
            if (token == null || token.id() <= 0 || isBlank(token.token())) {
                throw new GitLabIntegrationException("GitLab project access token rotate response is invalid");
            }
            return token;
        } catch (GitLabIntegrationException e) { throw e; }
        catch (RuntimeException e) { throw new GitLabIntegrationException("GitLab project access token rotate failed", e); }
    }

    // Why: 워크스페이스 삭제 시 GitLab 에 살아있는 PAT 를 남기면 유효기간까지 프로젝트 접근이 가능한
    // 토큰이 방치된다. 이미 없는 토큰(404)은 정리 목표가 달성된 상태이므로 성공으로 취급한다.
    public void revokeProjectAccessToken(String accessToken, long projectId, long tokenId) {
        try {
            apiClient.delete()
                    .uri("/projects/{projectId}/access_tokens/{tokenId}", projectId, tokenId)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // 이미 회수된 토큰. 추가 조치 없음.
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            // Why: revoke는 회수 대상 PAT 자신으로 인증한다. 401/403은 그 토큰이 이미 무효(회전·수동
            // revoke 등)라는 뜻이라, 남길 유효 토큰이 없으므로 404처럼 정리 완료로 간주하고 삭제를 계속한다.
            // 막아도 이 토큰으로는 어차피 revoke가 불가능하며, PAT는 만료(21일)로 자연 소멸한다.
            log.warn("GitLab PAT already invalid, treating revoke as done: projectId={}, tokenId={}, status={}",
                    projectId, tokenId, e.getStatusCode());
        } catch (RuntimeException e) {
            throw new GitLabIntegrationException("GitLab project access token revoke failed", e);
        }
    }

    public static final String DEFAULT_WEBHOOK_NAME = "Wassub Dashboard Webhook";
    public static final String DEFAULT_WEBHOOK_DESCRIPTION = "Wassub AI 코드 리뷰 및 MR 알림 수신용 웹훅";

    // Why: push_events는 GitLab 기본값이 켜짐이라 명시적으로 false를 보내야 한다. 켜두면 매 push마다
    // 수신부가 무의미하게 깨어난다. 422는 GitLab이 URL 자체를 거부한 경우라 로그에서 원인을 알아볼 수
    // 있게 URL을 메시지에 넣는다.
    public GitLabProjectHook createProjectHook(String accessToken, long projectId, String url, String token) {
        return createProjectHook(accessToken, projectId, DEFAULT_WEBHOOK_NAME, DEFAULT_WEBHOOK_DESCRIPTION, url, token);
    }

    public GitLabProjectHook createProjectHook(String accessToken, long projectId, String name, String description, String url, String token) {
        try {
            GitLabProjectHook hook = apiClient.post()
                    .uri("/projects/{projectId}/hooks", projectId)
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new CreateProjectHookRequest(name, description, url, token, true, true, false, true))
                    .retrieve().body(GitLabProjectHook.class);
            if (hook == null || hook.id() <= 0) {
                throw new GitLabIntegrationException("GitLab project hook response is invalid");
            }
            return hook;
        } catch (HttpClientErrorException.UnprocessableEntity e) {
            throw new GitLabIntegrationException("GitLab rejected the webhook URL: " + url, e);
        } catch (GitLabIntegrationException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new GitLabIntegrationException("GitLab project hook creation failed", e);
        }
    }

    // Why: 웹훅을 남기면 연동이 끊긴 뒤에도 GitLab 이 우리 서버로 이벤트를 계속 전송한다.
    public void deleteProjectHook(String accessToken, long projectId, long hookId) {
        try {
            apiClient.delete()
                    .uri("/projects/{projectId}/hooks/{hookId}", projectId, hookId)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // 이미 삭제된 웹훅. 추가 조치 없음.
        } catch (RuntimeException e) {
            throw new GitLabIntegrationException("GitLab project hook delete failed", e);
        }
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
    public record GitLabUser(long id, String username, String name, String email,
                              @JsonProperty("avatar_url") String avatarUrl) {}
    public record GitLabProjectHook(
            long id,
            String name,
            String description,
            String url,
            @JsonProperty("merge_requests_events") Boolean mergeRequestsEvents,
            @JsonProperty("note_events") Boolean noteEvents,
            @JsonProperty("push_events") Boolean pushEvents,
            @JsonProperty("token_present") Boolean tokenPresent) {}

    public record CreateProjectHookRequest(
            String name,
            String description,
            String url,
            String token,
            @JsonProperty("merge_requests_events") boolean mergeRequestsEvents,
            @JsonProperty("note_events") boolean noteEvents,
            @JsonProperty("push_events") boolean pushEvents,
            @JsonProperty("enable_ssl_verification") boolean enableSslVerification) {}

    public record GitLabTokenResponse(@JsonProperty("access_token") String accessToken,
                                      @JsonProperty("refresh_token") String refreshToken,
                                      @JsonProperty("token_type") String tokenType,
                                      @JsonProperty("expires_in") long expiresIn,
                                      @JsonProperty("scope") String scope) {}

    public record GitLabProject(long id, String name, boolean archived,
                                @JsonProperty("last_activity_at") Instant lastActivityAt,
                                GitLabNamespace namespace,
                                GitLabPermissions permissions) {
        public int projectAccessLevel() {
            if (permissions == null) return 0;
            if (permissions.projectAccess() != null) return permissions.projectAccess().accessLevel();
            if (permissions.groupAccess() != null) return permissions.groupAccess().accessLevel();
            return 0;
        }
    }

    public record GitLabNamespace(long id, @JsonProperty("full_path") String fullPath, String kind) {}

    public record GitLabPermissions(@JsonProperty("project_access") GitLabAccess projectAccess,
                                    @JsonProperty("group_access") GitLabAccess groupAccess) {}

    public record GitLabAccess(@JsonProperty("access_level") int accessLevel) {}

    public record GitLabProjectMember(long id, String username, String name,
                                      @JsonProperty("avatar_url") String avatarUrl,
                                      @JsonProperty("access_level") int accessLevel) {}

    public record GitLabProjectAccessToken(long id, String name, List<String> scopes,
                                           @JsonProperty("access_level") int accessLevel,
                                           @JsonProperty("expires_at") LocalDate expiresAt,
                                           String token, boolean active, boolean revoked) {}

    private record CreateProjectAccessTokenRequest(String name, List<String> scopes,
                                                   @JsonProperty("access_level") int accessLevel,
                                                   @JsonProperty("expires_at") String expiresAt) {}

    private record RotateProjectAccessTokenRequest(@JsonProperty("expires_at") String expiresAt) {}
}
