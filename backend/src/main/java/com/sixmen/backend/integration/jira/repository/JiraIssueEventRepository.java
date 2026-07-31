package com.sixmen.backend.integration.jira.repository;

import com.sixmen.backend.integration.jira.entity.JiraIssueEvent;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface JiraIssueEventRepository extends JpaRepository<JiraIssueEvent, Long> {

    /** 활동 피드용 — 프로젝트의 최근 이벤트. */
    List<JiraIssueEvent> findByWorkspaceIdAndProjectKeyOrderByOccurredAtDesc(
            Long workspaceId, String projectKey, Limit limit);

    long countByWorkspaceIdAndProjectKey(Long workspaceId, String projectKey);

    /** 보존 기간이 지난 이벤트 정리. */
    @Modifying
    @Query("delete from JiraIssueEvent e where e.occurredAt < :threshold")
    int deleteOlderThan(Instant threshold);
}
