package com.sixmen.backend.integration.jira.dto;

import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.service.JiraIssueMapper;

/**
 * 칸반 카드 1건. <b>프론트엔드 계약(§2)과 필드명이 1:1</b>이다.
 *
 * <p>상태 변경 응답도 같은 형태를 쓴다 — 프론트가 드래그 후 카드를 그대로 교체할 수 있어야 한다.
 *
 * @param statusCategory 칸반 열: {@code new}=To Do, {@code indeterminate}=In Progress, {@code done}=Done
 * @param availability   {@code blocked} | {@code waiting} | {@code ready}
 */
public record MyWorkIssueResponse(
        String key,
        String summary,
        String statusName,
        String statusCategory,
        String priority,
        String assigneeDisplayName,
        String dueDate,
        String availability
) {

    public static MyWorkIssueResponse from(JiraIssuesResponse.Issue issue) {
        return new MyWorkIssueResponse(
                issue.key(),
                JiraIssueMapper.summaryOf(issue),
                JiraIssueMapper.statusNameOf(issue),
                JiraIssueMapper.statusCategoryOf(issue),
                JiraIssueMapper.priorityOf(issue),
                JiraIssueMapper.assigneeNameOf(issue),
                JiraIssueMapper.dueDateOf(issue),
                JiraIssueMapper.availabilityOf(issue));
    }
}
