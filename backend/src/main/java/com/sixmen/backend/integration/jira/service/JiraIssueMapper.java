package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import java.util.List;

/**
 * Jira 이슈 응답에서 화면 값으로의 공통 변환.
 *
 * <p>내 작업 칸반과 이슈 상세가 같은 규칙을 써야 하므로 한곳에 모은다. 특히
 * {@link #availabilityOf}는 두 화면이 <b>같은 값을 내놓아야</b> 카드와 상세가 어긋나지 않는다.
 */
public final class JiraIssueMapper {

    /** Jira 원문 카테고리 키. 화면 열(To Do/In Progress/Done)과 1:1이다. */
    public static final String CATEGORY_NEW = "new";
    public static final String CATEGORY_IN_PROGRESS = "indeterminate";
    public static final String CATEGORY_DONE = "done";

    public static final String AVAILABILITY_BLOCKED = "blocked";
    public static final String AVAILABILITY_WAITING = "waiting";
    public static final String AVAILABILITY_READY = "ready";

    /** 선행 관계의 화면 표현. */
    public static final String RELATION_BLOCKING = "blocking";
    public static final String RELATION_REQUIRED = "required";
    public static final String RELATION_REFERENCE = "reference";

    private JiraIssueMapper() {
    }

    public static String summaryOf(JiraIssuesResponse.Issue issue) {
        return issue.fields() == null ? null : issue.fields().summary();
    }

    public static String statusNameOf(JiraIssuesResponse.Issue issue) {
        if (issue.fields() == null || issue.fields().status() == null) {
            return null;
        }
        return issue.fields().status().name();
    }

    public static String statusCategoryOf(JiraIssuesResponse.Issue issue) {
        if (issue.fields() == null
                || issue.fields().status() == null
                || issue.fields().status().statusCategory() == null) {
            return null;
        }
        return issue.fields().status().statusCategory().key();
    }

    public static String priorityOf(JiraIssuesResponse.Issue issue) {
        if (issue.fields() == null || issue.fields().priority() == null) {
            return null;
        }
        return issue.fields().priority().name();
    }

    public static String assigneeNameOf(JiraIssuesResponse.Issue issue) {
        if (issue.fields() == null || issue.fields().assignee() == null) {
            return null;
        }
        return issue.fields().assignee().displayName();
    }

    public static String dueDateOf(JiraIssuesResponse.Issue issue) {
        return issue.fields() == null ? null : issue.fields().duedate();
    }

    public static boolean isDone(JiraIssuesResponse.Issue issue) {
        return CATEGORY_DONE.equals(statusCategoryOf(issue));
    }

    public static List<JiraIssuesResponse.IssueLink> linksOf(JiraIssuesResponse.Issue issue) {
        if (issue.fields() == null || issue.fields().issuelinks() == null) {
            return List.of();
        }
        return issue.fields().issuelinks();
    }

    /**
     * 이 링크에서 <b>상대 이슈</b>. inward/outward 중 채워진 쪽이다.
     */
    public static JiraIssuesResponse.Issue counterpartOf(JiraIssuesResponse.IssueLink link) {
        return link.inwardIssue() != null ? link.inwardIssue() : link.outwardIssue();
    }

    /**
     * 현재 이슈 관점의 관계 유형.
     *
     * <p><b>방향을 함께 봐야 한다.</b> 링크 타입 이름만 보면 현재 이슈가 선행인지 후행인지
     * 뒤바뀐다. 예를 들어 {@code Blocks} 타입에서 상대가 {@code inwardIssue}면 "상대가 나를 막는"
     * 것이고, {@code outwardIssue}면 "내가 상대를 막는" 것이라 내 시작 가능 여부와 무관하다.
     *
     * <p>판별은 방향에 해당하는 라벨({@code type.inward}/{@code type.outward})의 문구로 한다.
     * Jira 기본 링크의 라벨은 "is blocked by", "is required by"처럼 수동태로 온다.
     *
     * @return blocking / required / reference 중 하나
     */
    public static String relationTypeOf(JiraIssuesResponse.IssueLink link) {
        if (link.type() == null) {
            return RELATION_REFERENCE;
        }

        // 상대가 inwardIssue면 현재 이슈에 대한 서술은 inward 라벨이다.
        boolean counterpartIsInward = link.inwardIssue() != null;
        String label = counterpartIsInward ? link.type().inward() : link.type().outward();
        String normalized = label == null ? "" : label.toLowerCase();

        // "is blocked by" — 상대가 나를 막는다. 내가 막는 쪽("blocks")은 내 상태와 무관하다.
        if (normalized.contains("blocked by")) {
            return RELATION_BLOCKING;
        }
        // "is required by" 계열 — 상대 완료가 필요하다.
        if (normalized.contains("required by") || normalized.contains("depends on")) {
            return RELATION_REQUIRED;
        }
        return RELATION_REFERENCE;
    }

    /**
     * 선행 관계를 반영한 작업 가능 상태.
     *
     * <p>미완료 {@code blocking}이 하나라도 있으면 {@code blocked}가 우선이고, 그다음 미완료
     * {@code required}가 있으면 {@code waiting}, 둘 다 없으면 {@code ready}다.
     * {@code reference}는 영향을 주지 않는다.
     *
     * <p>상대 이슈의 상태를 알 수 없으면(응답에 status가 없는 예외적 경우) <b>완료로 치지
     * 않는다</b> — 모르는 것을 완료로 가정하면 막힌 작업을 시작 가능으로 잘못 표시한다.
     */
    public static String availabilityOf(JiraIssuesResponse.Issue issue) {
        boolean waiting = false;

        for (JiraIssuesResponse.IssueLink link : linksOf(issue)) {
            JiraIssuesResponse.Issue counterpart = counterpartOf(link);
            if (counterpart == null) {
                continue;
            }

            String relation = relationTypeOf(link);
            if (RELATION_REFERENCE.equals(relation) || isDone(counterpart)) {
                continue;
            }

            if (RELATION_BLOCKING.equals(relation)) {
                return AVAILABILITY_BLOCKED;
            }
            waiting = true;
        }

        return waiting ? AVAILABILITY_WAITING : AVAILABILITY_READY;
    }
}
