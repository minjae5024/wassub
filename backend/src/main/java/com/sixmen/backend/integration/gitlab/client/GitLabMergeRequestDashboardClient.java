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
public class GitLabMergeRequestDashboardClient extends AbstractGitLabDashboardClient {

    private static final ParameterizedTypeReference<List<GitLabMergeRequestRecord>> MERGE_REQUEST_LIST_TYPE =
            new ParameterizedTypeReference<>() { };

    public GitLabMergeRequestDashboardClient(
            RestClient.Builder builder,
            @Value("${integration.gitlab.api-base-url}") String apiBaseUrl
    ) {
        super(builder, apiBaseUrl);
    }

    /**
     * Retrieves merge requests filtered for the dashboard list view.
     */
    public GitLabPageResult<GitLabMergeRequestRecord> list(
            String accessToken,
            long projectId,
            String state,
            String search,
            Long authorId,
            Long assigneeId,
            int page,
            int size
    ) {
        return getPage(
                accessToken,
                uriBuilder -> buildListUri(uriBuilder, projectId, state, search, authorId, assigneeId, page, size),
                MERGE_REQUEST_LIST_TYPE,
                page,
                size
        );
    }

    /**
     * Retrieves merge request detail by project-local iid.
     */
    public GitLabMergeRequestDetailRecord detail(String accessToken, long projectId, long iid) {
        return getBody(
                accessToken,
                uriBuilder -> uriBuilder.path("/projects/{projectId}/merge_requests/{iid}").build(projectId, iid),
                GitLabMergeRequestDetailRecord.class
        );
    }

    /**
     * Retrieves merge request changes by project-local iid.
     */
    public GitLabMergeRequestChangesRecord changes(String accessToken, long projectId, long iid) {
        return getBody(
                accessToken,
                uriBuilder -> uriBuilder.path("/projects/{projectId}/merge_requests/{iid}/changes")
                        .build(projectId, iid),
                GitLabMergeRequestChangesRecord.class
        );
    }

    private URI buildListUri(
            UriBuilder uriBuilder,
            long projectId,
            String state,
            String search,
            Long authorId,
            Long assigneeId,
            int page,
            int size
    ) {
        UriBuilder builder = uriBuilder.path("/projects/{projectId}/merge_requests");
        if (state != null) {
            builder.queryParam("state", state);
        }
        if (search != null) {
            builder.queryParam("search", search);
        }
        if (authorId != null) {
            builder.queryParam("author_id", authorId);
        }
        if (assigneeId != null) {
            builder.queryParam("assignee_id", assigneeId);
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

    public record GitLabFileChangeRecord(
            @JsonProperty("old_path") String oldPath,
            @JsonProperty("new_path") String newPath,
            @JsonProperty("new_file") Boolean newFile,
            @JsonProperty("renamed_file") Boolean renamedFile,
            @JsonProperty("deleted_file") Boolean deletedFile,
            String diff
    ) {
    }

    // Why: GitLab은 목록과 상세에 같은 MR 객체를 반환한다. 목록에서 상세와 같은 필드를 읽어두면
    // 대시보드 집계가 MR별 상세 조회를 추가로 부르지 않는다.
    public record GitLabMergeRequestRecord(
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
            // Why: merge_status는 충돌·리베이스 필요·승인 부족을 모두 cannot_be_merged로 합친다.
            // detailed_merge_status와 has_conflicts가 그 셋을 구분해주고,
            // blocking_discussions_resolved는 미해결 코멘트로 머지가 막혔는지 알려준다.
            @JsonProperty("detailed_merge_status") String detailedMergeStatus,
            @JsonProperty("has_conflicts") Boolean hasConflicts,
            @JsonProperty("blocking_discussions_resolved") Boolean blockingDiscussionsResolved
    ) {
    }

    public record GitLabMergeRequestDetailRecord(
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
            @JsonProperty("merged_at") Instant mergedAt,
            @JsonProperty("detailed_merge_status") String detailedMergeStatus,
            @JsonProperty("has_conflicts") Boolean hasConflicts,
            @JsonProperty("blocking_discussions_resolved") Boolean blockingDiscussionsResolved
    ) {
    }

    public record GitLabMergeRequestChangesRecord(
            @JsonProperty("id") Long mergeRequestId,
            Long iid,
            List<GitLabFileChangeRecord> changes
    ) {
    }
}
