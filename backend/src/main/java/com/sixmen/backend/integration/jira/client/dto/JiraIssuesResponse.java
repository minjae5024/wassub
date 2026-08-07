package com.sixmen.backend.integration.jira.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Map;

/**
 * 이슈 목록 응답. {@code sprint/{id}/issue}와 {@code board/{id}/issue}가 같은 형태다.
 *
 * <p>{@code total}이 {@code maxResults}보다 크면 {@code startAt}을 늘려가며 마저 수집해야 한다.
 * 실측 기준 스프린트 1개에 52건이 있어 기본 상한(50)을 넘는다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JiraIssuesResponse(
        int startAt,
        int maxResults,
        int total,
        List<Issue> issues
) {

    public List<Issue> issuesOrEmpty() {
        return issues == null ? List.of() : issues;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Issue(String key, Fields fields) {
    }

    /**
     * @param updated 마지막 수정 시각. 실측 형식은 {@code 2026-07-22T13:29:40.677+0900}
     * @param duedate 마감일 {@code yyyy-MM-dd}. 시각이 없다
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Fields(
            String summary,
            Status status,
            User assignee,
            Named priority,
            Named issuetype,
            String updated,
            String duedate,
            List<IssueLink> issuelinks
    ) {
    }

    /**
     * 이슈 링크 1건. {@code inwardIssue}/{@code outwardIssue} 중 <b>한쪽만</b> 채워진다.
     *
     * <p>채워진 쪽이 상대 이슈다. {@code inwardIssue}가 있으면 "현재 이슈 {@code type.inward} 상대",
     * {@code outwardIssue}가 있으면 "현재 이슈 {@code type.outward} 상대"로 읽는다. 방향과 타입을
     * 함께 봐야 현재 이슈가 선행인지 후행인지 뒤바뀌지 않는다.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record IssueLink(String id, LinkType type, Issue inwardIssue, Issue outwardIssue) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LinkType(String name, String inward, String outward) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Status(String name, StatusCategory statusCategory) {
    }

    /** {@code key}는 {@code new} / {@code indeterminate} / {@code done} 중 하나다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StatusCategory(String key, String name) {
    }

    /**
     * @param avatarUrls 크기별 URL 맵. 칸반 카드에는 {@code "24x24"}를 쓴다
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record User(String accountId, String displayName, Map<String, String> avatarUrls) {
    }

    /** 이름만 쓰는 값들(우선순위·이슈유형)의 공통 형태. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Named(String name) {
    }
}
