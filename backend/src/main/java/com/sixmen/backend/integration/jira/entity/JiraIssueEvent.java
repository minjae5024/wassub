package com.sixmen.backend.integration.jira.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Jira 이슈 변경 이벤트 1건. (위젯-구현-계획 5단계)
 *
 * <p>W4 활동 피드의 원천이다. "무엇이 바뀌었는지"는 REST로 얻을 수 없고 웹훅 페이로드의
 * {@code changelog}에만 있어서, 이벤트를 받는 즉시 이 테이블에 쌓아 둔다.
 *
 * <p><b>웹훅을 켠 날부터 축적된다.</b> 그 이전 이력은 없으므로, 필요하면 연동 시
 * {@code expand=changelog}로 1회 백필해야 한다.
 *
 * <p>보드가 아니라 {@code projectKey}로 묶는다. 웹훅 페이로드에는 boardId가 없고 프로젝트 정보만
 * 들어 있기 때문이다. 조회 시점에 boardId → projectKey로 바꿔 찾는다.
 */
@Entity
@Getter
@Table(
        name = "jira_issue_events",
        indexes = @Index(
                name = "idx_jira_issue_events_workspace_project_occurred",
                columnList = "workspace_id, project_key, occurred_at")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JiraIssueEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 팀(workspace) 단위 그룹 키. 웹훅도 workspaceId로 기록하고 활동 위젯도 workspaceId로 조회한다. */
    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    @Column(name = "project_key", nullable = false, length = 64)
    private String projectKey;

    @Column(name = "issue_key", nullable = false, length = 64)
    private String issueKey;

    @Column(name = "issue_summary", length = 512)
    private String issueSummary;

    /** {@code jira:issue_updated} 등 원본 이벤트 이름. */
    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    /** 변경을 일으킨 사람의 표시 이름. 시스템 변경이면 null일 수 있다. */
    @Column(name = "actor_name", length = 255)
    private String actorName;

    /** 바뀐 필드 이름({@code status}, {@code assignee}…). 코멘트 등 changelog가 없는 이벤트는 null. */
    @Column(name = "change_field", length = 128)
    private String changeField;

    @Column(name = "from_value", length = 512)
    private String fromValue;

    @Column(name = "to_value", length = 512)
    private String toValue;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Builder
    private JiraIssueEvent(Long workspaceId, String projectKey, String issueKey, String issueSummary,
                           String eventType, String actorName, String changeField, String fromValue,
                           String toValue, Instant occurredAt) {
        this.workspaceId = workspaceId;
        this.projectKey = projectKey;
        this.issueKey = issueKey;
        this.issueSummary = issueSummary;
        this.eventType = eventType;
        this.actorName = actorName;
        this.changeField = changeField;
        this.fromValue = fromValue;
        this.toValue = toValue;
        this.occurredAt = occurredAt;
    }
}
