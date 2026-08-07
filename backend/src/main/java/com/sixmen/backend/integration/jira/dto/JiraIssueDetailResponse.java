package com.sixmen.backend.integration.jira.dto;

import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.service.JiraIssueMapper;
import java.util.List;

/**
 * 선택 이슈 상세와 선행 작업. <b>프론트엔드 계약(§3)과 필드명이 1:1</b>이다.
 *
 * <p><b>{@code issue}와 {@code dependencies}의 필드 셋이 다르다.</b> 한쪽을 바꾸면 계약이 깨지니
 * 주의한다 — dependency는 이슈 키가 {@code issueKey}이고 {@code linkId}·{@code relationType}이
 * 있으며 담당자·마감일은 없다.
 */
public record JiraIssueDetailResponse(
        IssueSummary issue,
        String availability,
        List<Dependency> dependencies
) {

    public static JiraIssueDetailResponse from(JiraIssuesResponse.Issue issue) {
        List<Dependency> dependencies = JiraIssueMapper.linksOf(issue).stream()
                .map(Dependency::from)
                .filter(java.util.Objects::nonNull)
                .toList();

        return new JiraIssueDetailResponse(
                IssueSummary.from(issue),
                JiraIssueMapper.availabilityOf(issue),
                dependencies);
    }

    public record IssueSummary(
            String key,
            String summary,
            String statusName,
            String statusCategory,
            String priority,
            String assigneeDisplayName,
            String dueDate
    ) {

        static IssueSummary from(JiraIssuesResponse.Issue issue) {
            return new IssueSummary(
                    issue.key(),
                    JiraIssueMapper.summaryOf(issue),
                    JiraIssueMapper.statusNameOf(issue),
                    JiraIssueMapper.statusCategoryOf(issue),
                    JiraIssueMapper.priorityOf(issue),
                    JiraIssueMapper.assigneeNameOf(issue),
                    JiraIssueMapper.dueDateOf(issue));
        }
    }

    /**
     * @param linkId       Jira 링크 ID. 링크 편집은 이번 범위가 아니지만 계약상 내려준다
     * @param relationType {@code blocking} | {@code required} | {@code reference}
     */
    public record Dependency(
            String linkId,
            String issueKey,
            String summary,
            String statusName,
            String statusCategory,
            String priority,
            String relationType
    ) {

        static Dependency from(JiraIssuesResponse.IssueLink link) {
            JiraIssuesResponse.Issue counterpart = JiraIssueMapper.counterpartOf(link);
            if (counterpart == null) {
                return null;
            }

            return new Dependency(
                    link.id(),
                    counterpart.key(),
                    JiraIssueMapper.summaryOf(counterpart),
                    JiraIssueMapper.statusNameOf(counterpart),
                    JiraIssueMapper.statusCategoryOf(counterpart),
                    JiraIssueMapper.priorityOf(counterpart),
                    JiraIssueMapper.relationTypeOf(link));
        }
    }
}
