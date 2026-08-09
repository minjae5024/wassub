package com.sixmen.backend.integration.gitlab.webhook.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GitLabWebhookPayload(
        @JsonProperty("project_id") Long projectId,
        Project project,
        String ref,
        String before,
        String after,
        List<Commit> commits,
        User user,
        @JsonProperty("object_attributes") ObjectAttributes objectAttributes,
        List<Assignee> assignees,
        @JsonProperty("merge_request") MergeRequestRef mergeRequest
) {
    public Long resolvedProjectId() {
        return project != null && project.id() != null ? project.id() : projectId;
    }

    // Why: Note Hook의 MR 번호는 object_attributes가 아니라 최상위 merge_request에 있다.
    // 이벤트마다 위치가 달라 해석을 한 곳에 모은다.
    public Long resolvedMrIid(String event) {
        if ("Merge Request Hook".equals(event)) {
            return objectAttributes == null ? null : objectAttributes.iid();
        }
        if ("Note Hook".equals(event)) {
            return mergeRequest == null ? null : mergeRequest.iid();
        }
        return null;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Project(Long id) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Commit(String id) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MergeRequestRef(Long iid) {}

    // Why: MR을 연 사람의 실명은 object_attributes에 없다 — 거기엔 author_id(숫자)뿐이고
    // 실명은 최상위 user 객체에만 있다(2026-08-05 실측 확인).
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record User(Long id, String name) {}

    // Why: object_attributes.assignee_id/assignee_ids도 숫자 ID뿐이라 실명을 못 얻는다.
    // 실측 payload에는 단수 assignee 없이 assignees 배열만 온다 — 항상 배열로 다룬다.
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Assignee(Long id, String name) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ObjectAttributes(Long iid, String title, String action, String url,
                                   @JsonProperty("author_id") Long authorId,
                                   @JsonProperty("noteable_type") String noteableType,
                                   // Why: 코드가 실제로 바뀐 update에만 GitLab이 oldrev를 넣어준다.
                                   // 제목·label·reviewer 변경도 같은 action=update로 오므로 이 필드가
                                   // 유일한 구분자다(2026-08-03 실측 확인).
                                   String oldrev,
                                   Boolean draft,
                                   String state,
                                   @JsonProperty("last_commit") LastCommit lastCommit,
                                   // Note Hook의 코멘트 본문. Notes API의 body와 이름이 다르다.
                                   String note,
                                   // 머지 시 Jira 이슈 키를 뽑는 소스. 제목에 키가 없어도 브랜치명
                                   // 규칙(<type>/S15P11A502-<번호>-<설명>)이 있어 둘 다 본다.
                                   @JsonProperty("source_branch") String sourceBranch) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LastCommit(String id) {}
}
