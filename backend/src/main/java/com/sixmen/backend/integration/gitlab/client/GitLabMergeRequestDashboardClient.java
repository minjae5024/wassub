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
public class GitLabMergeRequestDashboardClient extends AbstractGitLabDashboardClient {

    private static final ParameterizedTypeReference<List<GitLabMergeRequestRecord>> MERGE_REQUEST_LIST_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<GitLabDiscussionRecord>> DISCUSSION_LIST_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<GitLabNoteRecord>> NOTE_LIST_TYPE =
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

    /**
     * Retrieves merge request discussions by project-local iid.
     */
    public GitLabPageResult<GitLabDiscussionRecord> discussions(
            String accessToken,
            long projectId,
            long iid,
            int page,
            int size
    ) {
        return getPage(
                accessToken,
                uriBuilder -> uriBuilder.path("/projects/{projectId}/merge_requests/{iid}/discussions")
                        .queryParam("page", page)
                        .queryParam("per_page", size)
                        .build(projectId, iid),
                DISCUSSION_LIST_TYPE,
                page,
                size
        );
    }

    /**
     * MR에 note를 작성한다. AI 리뷰 결과 게시용이며 <b>이 프로젝트에서 유일한 GitLab 쓰기 경로</b>다.
     */
    public GitLabNoteRecord createNote(String accessToken, long projectId, long iid, String body) {
        return postBody(
                accessToken,
                uriBuilder -> uriBuilder.path("/projects/{projectId}/merge_requests/{iid}/notes")
                        .build(projectId, iid),
                Map.of("body", body),
                GitLabNoteRecord.class
        );
    }

    /**
     * MR의 note 목록. AI 리뷰 marker 중복 검사에 쓴다.
     *
     * <p>페이지네이션을 하지 않는다 — marker 검사용이고, MR 하나의 note가 100개를 넘는 경우는
     * 이 기능 범위에서 고려하지 않는다.
     */
    public List<GitLabNoteRecord> notes(String accessToken, long projectId, long iid) {
        return getBody(
                accessToken,
                uriBuilder -> uriBuilder.path("/projects/{projectId}/merge_requests/{iid}/notes")
                        .queryParam("per_page", 100)
                        .build(projectId, iid),
                NOTE_LIST_TYPE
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
            // detailed_merge_status와 has_conflicts가 그 셋을 구분해준다.
            // blocking_discussions_resolved는 읽지 않는다 — 이 프로젝트는 인라인 diff 코멘트를 쓰지
            // 않아 resolvable 스레드가 없고, 실측(2026-07-29) MR 73건 전부 true인 상수였다.
            // 미해결 리뷰 코멘트 유무는 user_notes_count로 판단한다.
            @JsonProperty("detailed_merge_status") String detailedMergeStatus,
            @JsonProperty("has_conflicts") Boolean hasConflicts,
            // Why: MR 최신 커밋의 SHA. views/merge-requests/{iid}가 이 값으로 commit statuses
            // (Jenkins CI 결과)를 조회한다. 목록 응답에 이미 오므로 추가 호출이 필요 없다.
            String sha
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
            @JsonProperty("has_conflicts") Boolean hasConflicts
    ) {
    }

    public record GitLabMergeRequestChangesRecord(
            @JsonProperty("id") Long mergeRequestId,
            Long iid,
            List<GitLabFileChangeRecord> changes
    ) {
    }

    public record GitLabDiscussionRecord(
            String id,
            List<GitLabNoteRecord> notes
    ) {
    }

    // Why: individual_note·resolvable은 읽지 않는다 — 이 프로젝트는 인라인 diff 코멘트를 쓰지 않아
    // 실측(2026-07-31, MR 53) 전부 individual_note=true, resolvable=false인 상수였다.
    // system은 반드시 읽는다 — 같은 실측에서 9건 중 8건이 시스템 노트였다.
    public record GitLabNoteRecord(
            @JsonProperty("id") Long noteId,
            String body,
            Boolean system,
            GitLabUserRecord author,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt
    ) {
    }
}
