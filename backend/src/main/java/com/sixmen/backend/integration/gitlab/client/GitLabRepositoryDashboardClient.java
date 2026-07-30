package com.sixmen.backend.integration.gitlab.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriBuilder;

@Slf4j
@Component
public class GitLabRepositoryDashboardClient extends AbstractGitLabDashboardClient {

    private static final ParameterizedTypeReference<List<GitLabCommitRecord>> COMMIT_LIST_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<GitLabFileChangeRecord>> FILE_CHANGE_LIST_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<GitLabCommitMergeRequestRecord>> COMMIT_MERGE_REQUEST_LIST_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<GitLabCommitStatusRecord>> COMMIT_STATUS_LIST_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<GitLabBranchRecord>> BRANCH_LIST_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<GitLabProtectedBranchRecord>> PROTECTED_BRANCH_LIST_TYPE =
            new ParameterizedTypeReference<>() { };

    public GitLabRepositoryDashboardClient(
            RestClient.Builder builder,
            @Value("${integration.gitlab.api-base-url}") String apiBaseUrl
    ) {
        super(builder, apiBaseUrl);
    }

    /**
     * Retrieves a paged commit list filtered for the repository dashboard.
     */
    public GitLabPageResult<GitLabCommitRecord> commits(
            String accessToken,
            long projectId,
            String refName,
            String path,
            String author,
            Instant since,
            Instant until,
            Boolean withStats,
            int page,
            int size
    ) {
        return getPage(
                accessToken,
                uriBuilder -> buildCommitsUri(uriBuilder, projectId, refName, path, author, since, until, withStats, page, size),
                COMMIT_LIST_TYPE,
                page,
                size
        );
    }

    /**
     * Retrieves commit detail for the given sha.
     */
    public GitLabCommitDetailRecord commitDetail(String accessToken, long projectId, String sha) {
        return getBody(
                accessToken,
                uriBuilder -> uriBuilder.path("/projects/{projectId}/repository/commits/{sha}").build(projectId, sha),
                GitLabCommitDetailRecord.class
        );
    }

    /**
     * Retrieves the file-level diff for the given commit sha.
     */
    public List<GitLabFileChangeRecord> diff(String accessToken, long projectId, String sha) {
        return getBody(
                accessToken,
                uriBuilder -> uriBuilder.path("/projects/{projectId}/repository/commits/{sha}/diff").build(projectId, sha),
                FILE_CHANGE_LIST_TYPE
        );
    }

    /**
     * Retrieves merge requests connected to the given commit sha.
     */
    public List<GitLabCommitMergeRequestRecord> mergeRequests(String accessToken, long projectId, String sha) {
        return getBody(
                accessToken,
                uriBuilder -> uriBuilder.path("/projects/{projectId}/repository/commits/{sha}/merge_requests")
                        .build(projectId, sha),
                COMMIT_MERGE_REQUEST_LIST_TYPE
        );
    }

    /**
     * Retrieves commit status entries filtered for the repository dashboard.
     */
    public GitLabPageResult<GitLabCommitStatusRecord> statuses(
            String accessToken,
            long projectId,
            String sha,
            String ref,
            String stage,
            String name,
            Long pipelineId,
            Boolean all,
            int page,
            int size
    ) {
        return getPage(
                accessToken,
                uriBuilder -> buildStatusesUri(uriBuilder, projectId, sha, ref, stage, name, pipelineId, all, page, size),
                COMMIT_STATUS_LIST_TYPE,
                page,
                size
        );
    }

    /**
     * Retrieves repository branches filtered for the dashboard.
     */
    public GitLabPageResult<GitLabBranchRecord> branches(
            String accessToken,
            long projectId,
            String search,
            String regex,
            String sort,
            int page,
            int size
    ) {
        return getPage(
                accessToken,
                uriBuilder -> buildBranchesUri(uriBuilder, projectId, search, regex, sort, page, size),
                BRANCH_LIST_TYPE,
                page,
                size
        );
    }

    /**
     * Retrieves protected branches filtered for the dashboard.
     */
    public List<GitLabProtectedBranchRecord> protectedBranches(String accessToken, long projectId, String search) {
        return getBody(
                accessToken,
                uriBuilder -> {
                    UriBuilder builder = uriBuilder.path("/projects/{projectId}/protected_branches");
                    if (search != null) {
                        builder.queryParam("search", search);
                    }
                    return builder.build(projectId);
                },
                PROTECTED_BRANCH_LIST_TYPE
        );
    }

    private URI buildCommitsUri(
            UriBuilder uriBuilder,
            long projectId,
            String refName,
            String path,
            String author,
            Instant since,
            Instant until,
            Boolean withStats,
            int page,
            int size
    ) {
        UriBuilder builder = uriBuilder.path("/projects/{projectId}/repository/commits");
        if (refName != null) {
            builder.queryParam("ref_name", refName);
        }
        if (path != null) {
            builder.queryParam("path", path);
        }
        if (author != null) {
            builder.queryParam("author", author);
        }
        if (since != null) {
            builder.queryParam("since", since);
        }
        if (until != null) {
            builder.queryParam("until", until);
        }
        if (withStats != null) {
            builder.queryParam("with_stats", withStats);
        }
        return builder.queryParam("page", page)
                .queryParam("per_page", size)
                .build(projectId);
    }

    private URI buildStatusesUri(
            UriBuilder uriBuilder,
            long projectId,
            String sha,
            String ref,
            String stage,
            String name,
            Long pipelineId,
            Boolean all,
            int page,
            int size
    ) {
        UriBuilder builder = uriBuilder.path("/projects/{projectId}/repository/commits/{sha}/statuses");
        if (ref != null) {
            builder.queryParam("ref", ref);
        }
        if (stage != null) {
            builder.queryParam("stage", stage);
        }
        if (name != null) {
            builder.queryParam("name", name);
        }
        if (pipelineId != null) {
            builder.queryParam("pipeline_id", pipelineId);
        }
        if (all != null) {
            builder.queryParam("all", all);
        }
        return builder.queryParam("page", page)
                .queryParam("per_page", size)
                .build(projectId, sha);
    }

    private URI buildBranchesUri(
            UriBuilder uriBuilder,
            long projectId,
            String search,
            String regex,
            String sort,
            int page,
            int size
    ) {
        UriBuilder builder = uriBuilder.path("/projects/{projectId}/repository/branches");
        if (search != null) {
            builder.queryParam("search", search);
        }
        if (regex != null) {
            builder.queryParam("regex", regex);
        }
        if (sort != null) {
            builder.queryParam("sort", sort);
        }
        return builder.queryParam("page", page)
                .queryParam("per_page", size)
                .build(projectId);
    }

    public record GitLabUserRecord(
            @JsonProperty("id") Long userId,
            String username,
            String name,
            @JsonProperty("avatar_url") String avatarUrl
    ) {
    }

    public record GitLabCommitRecord(
            @JsonProperty("id") String sha,
            @JsonProperty("short_id") String shortSha,
            String title,
            @JsonProperty("author_name") String authorName,
            @JsonProperty("authored_date") Instant authoredAt,
            @JsonProperty("committed_date") Instant committedAt,
            @JsonProperty("web_url") String webUrl
    ) {
    }

    public record GitLabCommitStatsRecord(
            Integer additions,
            Integer deletions,
            Integer total
    ) {
    }

    public record GitLabCommitDetailRecord(
            @JsonProperty("id") String sha,
            @JsonProperty("short_id") String shortSha,
            String title,
            String message,
            @JsonProperty("author_name") String authorName,
            @JsonProperty("author_email") String authorEmail,
            @JsonProperty("committer_name") String committerName,
            @JsonProperty("committer_email") String committerEmail,
            @JsonProperty("authored_date") Instant authoredAt,
            @JsonProperty("committed_date") Instant committedAt,
            @JsonProperty("web_url") String webUrl,
            GitLabCommitStatsRecord stats
    ) {
    }

    public record GitLabFileChangeRecord(
            @JsonProperty("old_path") String oldPath,
            @JsonProperty("new_path") String newPath,
            @JsonProperty("new_file") Boolean newFile,
            @JsonProperty("renamed_file") Boolean renamedFile,
            @JsonProperty("deleted_file") Boolean deletedFile,
            String diff
    ) {
    }

    public record GitLabCommitMergeRequestRecord(
            @JsonProperty("id") Long mergeRequestId,
            Long iid,
            String title,
            String state,
            GitLabUserRecord author,
            @JsonProperty("web_url") String webUrl,
            @JsonProperty("merge_status") String mergeStatus,
            @JsonProperty("source_branch") String sourceBranch,
            @JsonProperty("target_branch") String targetBranch,
            List<GitLabUserRecord> assignees,
            List<GitLabUserRecord> reviewers,
            Boolean draft,
            @JsonProperty("user_notes_count") Integer userNotesCount,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt,
            @JsonProperty("detailed_merge_status") String detailedMergeStatus,
            @JsonProperty("has_conflicts") Boolean hasConflicts,
            @JsonProperty("blocking_discussions_resolved") Boolean blockingDiscussionsResolved
    ) {
    }

    public record GitLabPipelineRecord(
            @JsonProperty("id") Long pipelineId
    ) {
    }

    public record GitLabCommitStatusRecord(
            @JsonProperty("id") Long statusId,
            String sha,
            String ref,
            String status,
            String name,
            @JsonProperty("target_url") String targetUrl,
            String description,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("started_at") Instant startedAt,
            @JsonProperty("finished_at") Instant finishedAt,
            @JsonProperty("allow_failure") boolean allowFailure,
            Double coverage,
            GitLabPipelineRecord pipeline
    ) {
    }

    public record GitLabBranchCommitRecord(
            @JsonProperty("id") String sha,
            @JsonProperty("short_id") String shortSha,
            String title,
            @JsonProperty("author_name") String authorName,
            @JsonProperty("created_at") Instant createdAt
    ) {
    }

    public record GitLabBranchRecord(
            String name,
            GitLabBranchCommitRecord commit,
            boolean merged,
            @JsonProperty("protected") boolean protectedBranch,
            @JsonProperty("developers_can_push") boolean developersCanPush,
            @JsonProperty("developers_can_merge") boolean developersCanMerge,
            @JsonProperty("can_push") boolean canPush,
            @JsonProperty("default") boolean defaultBranch,
            @JsonProperty("web_url") String webUrl
    ) {
    }

    public record GitLabAccessLevelRecord(
            @JsonProperty("access_level") Integer accessLevel,
            @JsonProperty("access_level_description") String accessLevelDescription
    ) {
    }

    public record GitLabProtectedBranchRecord(
            String name,
            @JsonProperty("push_access_levels") List<GitLabAccessLevelRecord> pushAccessLevels,
            @JsonProperty("merge_access_levels") List<GitLabAccessLevelRecord> mergeAccessLevels,
            // Why: lab.ssafy.com은 이 세 필드를 null로 보낼 수 있다. code_owner_approval_required는
            // Premium 기능이라 CE에서 null로 왔다. primitive로 받으면 Jackson이 역직렬화에 실패한다.
            @JsonProperty("allow_force_push") Boolean allowForcePush,
            @JsonProperty("code_owner_approval_required") Boolean codeOwnerApprovalRequired,
            Boolean inherited
    ) {
    }
}
