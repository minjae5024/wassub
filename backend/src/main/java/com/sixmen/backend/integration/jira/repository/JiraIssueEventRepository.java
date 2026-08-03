package com.sixmen.backend.integration.jira.repository;

import com.sixmen.backend.integration.jira.entity.JiraIssueEvent;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JiraIssueEventRepository extends JpaRepository<JiraIssueEvent, Long> {

    /** 활동 피드용 — 프로젝트의 최근 이벤트. */
    List<JiraIssueEvent> findByWorkspaceIdAndProjectKeyOrderByOccurredAtDesc(
            Long workspaceId, String projectKey, Limit limit);

    long countByWorkspaceIdAndProjectKey(Long workspaceId, String projectKey);

    /** 보존 기간이 지난 이벤트 정리. */
    @Modifying
    @Query("delete from JiraIssueEvent e where e.occurredAt < :threshold")
    int deleteOlderThan(Instant threshold);

    /** 워크스페이스 삭제 시 그 팀의 활동 이벤트를 일괄 제거한다(workspace 단위). */
    @Modifying
    @Query("delete from JiraIssueEvent e where e.workspaceId = :workspaceId")
    int deleteAllByWorkspaceId(@Param("workspaceId") Long workspaceId);
}
