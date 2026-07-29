package com.sixmen.backend.integration.gitlab.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriBuilder;

@Slf4j
@Component
public class GitLabProjectDashboardClient extends AbstractGitLabDashboardClient {

    private static final ParameterizedTypeReference<Map<String, Double>> LANGUAGE_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<GitLabMemberRecord>> MEMBER_LIST_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<GitLabProjectEventRecord>> EVENT_LIST_TYPE =
            new ParameterizedTypeReference<>() { };

    public GitLabProjectDashboardClient(
            RestClient.Builder builder,
            @Value("${integration.gitlab.api-base-url}") String apiBaseUrl
    ) {
        super(builder, apiBaseUrl);
    }

    /**
     * Retrieves the connected GitLab project summary for the dashboard header.
     */
    public GitLabProjectRecord project(String accessToken, long projectId) {
        return getBody(accessToken, uriBuilder -> uriBuilder.path("/projects/{projectId}").build(projectId),
                GitLabProjectRecord.class);
    }

    /**
     * Retrieves the language distribution map for the connected GitLab project.
     */
    public Map<String, Double> languages(String accessToken, long projectId) {
        return getBody(accessToken, uriBuilder -> uriBuilder.path("/projects/{projectId}/languages").build(projectId),
                LANGUAGE_TYPE);
    }

    /**
     * Retrieves a paged member list and GitLab pagination headers for the connected project.
     */
    public GitLabPageResult<GitLabMemberRecord> members(String accessToken, long projectId, int page, int size) {
        return getPage(
                accessToken,
                uriBuilder -> uriBuilder.path("/projects/{projectId}/members")
                        .queryParam("page", page)
                        .queryParam("per_page", size)
                        .build(projectId),
                MEMBER_LIST_TYPE,
                page,
                size
        );
    }

    /**
     * Retrieves project events filtered by the provided dashboard query parameters.
     */
    public GitLabPageResult<GitLabProjectEventRecord> events(
            String accessToken,
            long projectId,
            String action,
            String targetType,
            Instant before,
            Instant after,
            String sort,
            int page,
            int size
    ) {
        return getPage(
                accessToken,
                uriBuilder -> buildEventsUri(
                        uriBuilder,
                        projectId,
                        action,
                        targetType,
                        before,
                        after,
                        sort,
                        page,
                        size
                ),
                EVENT_LIST_TYPE,
                page,
                size
        );
    }

    private URI buildEventsUri(
            UriBuilder uriBuilder,
            long projectId,
            String action,
            String targetType,
            Instant before,
            Instant after,
            String sort,
            int page,
            int size
    ) {
        UriBuilder builder = uriBuilder.path("/projects/{projectId}/events");
        if (action != null) {
            builder.queryParam("action", action);
        }
        if (targetType != null) {
            builder.queryParam("target_type", targetType);
        }
        if (before != null) {
            builder.queryParam("before", before);
        }
        if (after != null) {
            builder.queryParam("after", after);
        }
        if (sort != null) {
            builder.queryParam("sort", sort);
        }
        return builder.queryParam("page", page)
                .queryParam("per_page", size)
                .build(projectId);
    }

    public record GitLabProjectRecord(
            @JsonProperty("id") Long projectId,
            String name,
            @JsonProperty("path_with_namespace") String pathWithNamespace,
            String description,
            @JsonProperty("default_branch") String defaultBranch,
            String visibility,
            boolean archived,
            @JsonProperty("last_activity_at") Instant lastActivityAt,
            @JsonProperty("web_url") String webUrl
    ) {
    }

    public record GitLabUserRecord(
            @JsonProperty("id") Long userId,
            String username,
            String name,
            @JsonProperty("avatar_url") String avatarUrl
    ) {
    }

    public record GitLabMemberRecord(
            @JsonProperty("id") Long userId,
            String username,
            String name,
            @JsonProperty("avatar_url") String avatarUrl,
            @JsonProperty("access_level") Integer accessLevel,
            @JsonProperty("access_level_description") String accessLevelDescription
    ) {
    }

    public record GitLabProjectEventPushDataRecord(
            @JsonProperty("commit_count") Integer commitCount,
            String action,
            @JsonProperty("ref_type") String refType,
            @JsonProperty("commit_from") String commitFrom,
            @JsonProperty("commit_to") String commitTo,
            String ref
    ) {
    }

    public record GitLabProjectEventRecord(
            @JsonProperty("id") Long eventId,
            @JsonProperty("action_name") String actionName,
            @JsonProperty("target_id") Long targetId,
            @JsonProperty("target_type") String targetType,
            @JsonProperty("target_title") String targetTitle,
            GitLabUserRecord author,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("push_data") GitLabProjectEventPushDataRecord pushData
    ) {
    }
}
