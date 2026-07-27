package com.sixmen.backend.integration.jira.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraSprintsResponse;
import com.sixmen.backend.integration.jira.dto.*;
import com.sixmen.backend.integration.jira.dto.SprintDashboardResponse.Kanban;
import com.sixmen.backend.integration.jira.dto.SprintDashboardResponse.MemberWorkload;
import com.sixmen.backend.integration.jira.dto.SprintDashboardResponse.SprintSummary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * 위젯 데이터 조립.
 *
 * <p>Jira 응답을 프론트엔드-API-명세서의 모양으로 옮기는 것이 이 클래스의 역할이다. 응답 필드명은
 * 명세서와 1:1이므로 <b>한쪽을 바꾸면 반드시 다른 쪽도 고쳐야 한다.</b>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraWidgetService {

    /**
     * 날짜 계산 기준 시간대.
     *
     * <p>Jira의 {@code endDate}는 UTC({@code ...Z})다. UTC 기준으로 날짜를 자르면 한국 시간과
     * 하루가 어긋나므로 반드시 변환한 뒤 날짜만 취한다.
     */
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private static final String UNASSIGNED = "미할당";
    private static final String AVATAR_SIZE = "24x24";

    private static final String CATEGORY_DONE = "done";
    private static final String CATEGORY_IN_PROGRESS = "indeterminate";

    private static final String ACTIVITY_JQL = "order by updated DESC";
    private static final int ACTIVITY_LIMIT = 8;

    private static final String DUE_JQL =
            "duedate is not EMPTY AND statusCategory != Done order by duedate ASC";
    private static final int DUE_LIMIT = 10;

    // --- 캐시 (2단계) ---
    //
    // 키는 boardId 기준이다. 팀원 전원이 같은 권한이라는 전제(architecture.md ADR 3)에서
    // 팀 단위 캐시로 안전하다. `assignee = currentUser()` 같은 개인화 위젯을 추가할 때는
    // 반드시 키에 userId를 덧붙여 분리해야 한다.
    //
    // /boards는 캐시하지 않는다. 연동 계정마다 보이는 보드가 다르므로 공유하면 안 된다.

    private static final Duration SPRINT_TTL = Duration.ofSeconds(45);
    private static final Duration ACTIVITY_TTL = Duration.ofSeconds(45);
    /** 마감일은 변경 빈도가 낮아 길게 잡는다. */
    private static final Duration DUE_TTL = Duration.ofMinutes(5);

    /**
     * 보드 접근 권한 확인 결과의 수명.
     *
     * <p>권한이 회수돼도 이 시간만큼은 통과하므로 짧게 잡는다. 반대로 너무 짧으면 위젯 호출마다
     * Jira 확인 요청이 붙는다.
     */
    private static final Duration ACCESS_TTL = Duration.ofMinutes(15);


    private final JiraApiClient apiClient;
    private final SingleFlightCache cache;
    private final JiraEventLogService eventLogService;

    /**
     * 연동 계정이 접근 가능한 보드 목록.
     *
     * <p>계정마다 접근 가능한 보드가 다르므로 <b>캐시하지 않는다.</b>
     */
    public List<BoardResponse> boards(Long userId) {
        return apiClient.boards(userId).boardsOrEmpty().stream()
                .map(board -> new BoardResponse(
                        board.id(),
                        board.name(),
                        board.location() == null ? null : board.location().projectName()))
                .toList();
    }

    /**
     * W1·W2·W3 — 활성 스프린트 요약 + 칸반 + 팀원별 작업량.
     *
     * <p>Jira를 2번 호출한다(활성 스프린트 → 그 스프린트의 이슈). 이슈 응답 하나로 세 위젯을 모두
     * 만들기 때문에 프론트가 나눠 호출할 필요가 없다.
     */
    public SprintDashboardResponse sprintDashboard(Long userId, long boardId) {
        assertBoardAccessible(userId, boardId);
        return cache.loadWithStaleFallback(
                cacheKey(userId, boardId, "sprint"), SPRINT_TTL, new TypeReference<>() {
                },
                () -> loadSprintDashboard(userId, boardId));
    }

    private SprintDashboardResponse loadSprintDashboard(Long userId, long boardId) {
        List<JiraSprintsResponse.Sprint> sprints = apiClient.activeSprints(userId, boardId).sprintsOrEmpty();
        if (sprints.isEmpty()) {
            // 진행 중인 스프린트가 없는 정상 상태다.
            return SprintDashboardResponse.empty();
        }

        JiraSprintsResponse.Sprint sprint = sprints.getFirst();
        List<JiraIssuesResponse.Issue> issues = apiClient.allSprintIssues(userId, sprint.id());

        return new SprintDashboardResponse(
                true,
                toSummary(sprint, issues),
                toKanban(issues),
                toWorkload(issues));
    }

    /**
     * W4 — 보드 전체 이슈를 업데이트 최신순으로.
     */
    public List<ActivityItem> activities(Long userId, long boardId) {
        String projectKey = assertBoardAccessible(userId, boardId);
        return cache.loadWithStaleFallback(
                cacheKey(userId, boardId, "activity"), ACTIVITY_TTL, new TypeReference<>() {
                },
                () -> loadActivities(userId, boardId, projectKey));
    }

    /**
     * 이벤트 로그가 충분히 쌓였으면 그쪽을, 아니면 REST를 쓴다.
     *
     * <p>이벤트 로그는 <b>웹훅을 켠 날부터</b> 쌓이므로 초기에는 비어 있다. 1~2건만 있는 상태에서
     * 그쪽으로 넘어가면 피드가 갑자기 빈약해지므로, 한 화면을 채울 만큼({@link #ACTIVITY_LIMIT}건)
     * 모인 뒤에 전환한다. 섞어서 보여주지 않는 이유는 두 출처의 의미가 다르기 때문이다 —
     * REST는 "현재 상태", 이벤트는 "그때의 변경"이다.
     */
    private List<ActivityItem> loadActivities(Long userId, long boardId, String projectKey) {
        if (projectKey != null && eventLogService.countFor(userId, projectKey) >= ACTIVITY_LIMIT) {
            return eventLogService.recentEvents(userId, projectKey, ACTIVITY_LIMIT).stream()
                    .map(ActivityItem::fromEvent)
                    .toList();
        }

        return apiClient
                .boardIssues(userId, boardId, ACTIVITY_JQL, "summary,status,updated", ACTIVITY_LIMIT)
                .issuesOrEmpty().stream()
                .map(issue -> ActivityItem.fromRest(
                        issue.key(),
                        summaryOf(issue),
                        statusNameOf(issue),
                        statusCategoryOf(issue),
                        issue.fields() == null ? null : issue.fields().updated()))
                .toList();
    }


    /**
     * W5 — 마감일이 있는 미완료 이슈를 임박순으로.
     */
    public List<DueItem> dueIssues(Long userId, long boardId) {
        assertBoardAccessible(userId, boardId);
        return cache.loadWithStaleFallback(
                cacheKey(userId, boardId, "due"), DUE_TTL, new TypeReference<>() {
                },
                () -> loadDueIssues(userId, boardId));
    }

    /**
     * <b>주의</b>: {@code dDay}는 조회 시점에 계산되어 캐시에 그대로 담긴다. TTL(5분) 동안은
     * 자정을 넘겨도 값이 바뀌지 않는다. 날짜 경과로 생기는 "기한 초과"는 웹훅으로도 잡히지
     * 않으므로, 정확도가 중요해지면 일일 스케줄러로 재평가해야 한다(위젯-구현-계획 §6).
     */
    private List<DueItem> loadDueIssues(Long userId, long boardId) {
        LocalDate today = LocalDate.now(ZONE);

        return apiClient
                .boardIssues(userId, boardId, DUE_JQL, "summary,status,duedate", DUE_LIMIT)
                .issuesOrEmpty().stream()
                // JQL로 걸러지지만 방어적으로 한 번 더 확인한다.
                .filter(issue -> issue.fields() != null && issue.fields().duedate() != null)
                .map(issue -> {
                    String dueDate = issue.fields().duedate();
                    return new DueItem(
                            issue.key(),
                            summaryOf(issue),
                            statusNameOf(issue),
                            statusCategoryOf(issue),
                            dueDate,
                            (int) ChronoUnit.DAYS.between(today, LocalDate.parse(dueDate)));
                })
                .toList();
    }

    /**
     * 캐시 키. 개인화 위젯을 추가할 때는 여기에 userId를 덧붙여 분리해야 한다.
     */
    private String cacheKey(Long ownerId, long boardId, String widget) {
        // Redis는 provider 구분 없는 단일 keyspace다. boardId가 다른 provider의 ID와 겹칠 수
        // 있으므로 jira 네임스페이스로 격리한다.
        return "jira:w:" + ownerId + ":" + boardId + ":" + widget;
    }

    /**
     * 요청자가 이 보드를 볼 수 있는지 확인한다. <b>캐시를 읽기 전에 반드시 호출한다.</b>
     *
     * <p>위젯 캐시는 boardId 단위라 사용자 간에 공유된다. 확인 없이 내려주면, 캐시가 채워져 있는
     * 동안 <b>권한 없는 사용자도 남의 보드 데이터를 받게 된다</b> — 캐시가 없을 때는 요청자 토큰으로
     * 호출해 403이 나던 것이, 캐시 히트만으로 통과해 버린다.
     *
     * <p>확인 결과는 사용자별로 짧게 캐시한다. 권한이 회수돼도 이 TTL 동안은 통과하므로 길게 잡지
     * 않는다. 실패는 캐시하지 않으므로(단일 비행 캐시의 규칙) 권한이 생기면 즉시 반영된다.
     *
     * <p>팀 모델이 도입되면 이 확인을 "요청자가 그 팀 소속인가"로 대체하고 캐시 키를
     * {@code w:{teamId}:{widget}}으로 바꾸는 편이 호출 없이 끝나 더 저렴하다.
     *
     * <p><b>확인 결과로 projectKey를 함께 담아 둔다.</b> 같은 {@code board/{id}} 응답에서 나오는
     * 값이라, 활동 피드가 필요로 하는 boardId→projectKey 변환을 위해 따로 호출할 이유가 없다.
     *
     * @return 보드가 속한 프로젝트 키. 프로젝트 정보가 없으면 null
     */
    private String assertBoardAccessible(Long userId, long boardId) {
        // 캐시는 null을 "값 없음"과 구분하지 못하므로 빈 문자열로 저장하고 여기서 되돌린다.
        String projectKey = cache.getOrLoad(
                "jira:access:" + userId + ":" + boardId, ACCESS_TTL, new TypeReference<String>() {
                },
                () -> {
                    // 볼 수 없는 보드면 여기서 403/404가 그대로 올라간다.
                    var location = apiClient.board(userId, boardId).location();
                    return location == null || location.projectKey() == null ? "" : location.projectKey();
                });
        return projectKey == null || projectKey.isEmpty() ? null : projectKey;
    }

    // --- W1 ---

    private SprintSummary toSummary(JiraSprintsResponse.Sprint sprint, List<JiraIssuesResponse.Issue> issues) {
        int total = issues.size();
        int done = (int) issues.stream().filter(issue -> CATEGORY_DONE.equals(statusCategoryOf(issue))).count();
        int progressPct = total == 0 ? 0 : Math.round(done * 100f / total);

        return new SprintSummary(
                sprint.name(),
                sprint.goal() == null ? "" : sprint.goal(),
                sprint.startDate(),
                sprint.endDate(),
                dDayFrom(sprint.endDate()),
                total,
                done,
                progressPct);
    }

    /**
     * 종료일까지 남은 일수. 종료일이 없거나 파싱할 수 없으면 null.
     */
    private Integer dDayFrom(String endDate) {
        if (endDate == null || endDate.isBlank()) {
            return null;
        }
        try {
            LocalDate end = OffsetDateTime.parse(endDate).atZoneSameInstant(ZONE).toLocalDate();
            return (int) ChronoUnit.DAYS.between(LocalDate.now(ZONE), end);
        } catch (DateTimeParseException e) {
            log.warn("스프린트 종료일을 해석하지 못했습니다: endDate={}", endDate);
            return null;
        }
    }

    // --- W2 ---

    private Kanban toKanban(List<JiraIssuesResponse.Issue> issues) {
        List<IssueCard> todo = new ArrayList<>();
        List<IssueCard> inProgress = new ArrayList<>();
        List<IssueCard> done = new ArrayList<>();

        for (JiraIssuesResponse.Issue issue : issues) {
            String category = statusCategoryOf(issue);
            IssueCard card = toCard(issue, category);
            switch (category == null ? "" : category) {
                case CATEGORY_DONE -> done.add(card);
                case CATEGORY_IN_PROGRESS -> inProgress.add(card);
                // new를 포함해 그 외 카테고리는 전부 todo로 모은다(카드 유실 방지).
                default -> todo.add(card);
            }
        }
        return new Kanban(todo, inProgress, done);
    }

    private IssueCard toCard(JiraIssuesResponse.Issue issue, String category) {
        JiraIssuesResponse.Fields fields = issue.fields();
        JiraIssuesResponse.User assignee = fields == null ? null : fields.assignee();

        return new IssueCard(
                issue.key(),
                summaryOf(issue),
                category,
                assignee == null ? null : assignee.displayName(),
                avatarOf(assignee),
                fields == null || fields.issuetype() == null ? null : fields.issuetype().name(),
                fields == null || fields.priority() == null ? null : fields.priority().name());
    }

    // --- W3 ---

    /**
     * 담당자별 집계. 미할당은 하나로 묶고, 총합 내림차순으로 정렬한다.
     */
    private List<MemberWorkload> toWorkload(List<JiraIssuesResponse.Issue> issues) {
        // accountId 기준으로 묶되, 표시에 필요한 이름·아바타를 함께 들고 다닌다.
        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, String> avatars = new LinkedHashMap<>();

        for (JiraIssuesResponse.Issue issue : issues) {
            JiraIssuesResponse.User assignee = issue.fields() == null ? null : issue.fields().assignee();
            String key = assignee == null || assignee.accountId() == null ? UNASSIGNED : assignee.accountId();

            names.putIfAbsent(key, assignee == null ? UNASSIGNED : assignee.displayName());
            avatars.putIfAbsent(key, avatarOf(assignee));

            int[] tally = counts.computeIfAbsent(key, k -> new int[3]);
            String category = statusCategoryOf(issue);
            if (CATEGORY_DONE.equals(category)) {
                tally[0]++;
            } else if (CATEGORY_IN_PROGRESS.equals(category)) {
                tally[1]++;
            } else {
                tally[2]++;
            }
        }

        return counts.entrySet().stream()
                .map(entry -> new MemberWorkload(
                        names.get(entry.getKey()),
                        avatars.get(entry.getKey()),
                        entry.getValue()[0],
                        entry.getValue()[1],
                        entry.getValue()[2]))
                .sorted(Comparator.comparingInt(MemberWorkload::total).reversed())
                .toList();
    }

    // --- 공통 추출 ---

    private String summaryOf(JiraIssuesResponse.Issue issue) {
        return issue.fields() == null ? null : issue.fields().summary();
    }

    private String statusNameOf(JiraIssuesResponse.Issue issue) {
        if (issue.fields() == null || issue.fields().status() == null) {
            return null;
        }
        return issue.fields().status().name();
    }

    private String statusCategoryOf(JiraIssuesResponse.Issue issue) {
        if (issue.fields() == null
                || issue.fields().status() == null
                || issue.fields().status().statusCategory() == null) {
            return null;
        }
        return issue.fields().status().statusCategory().key();
    }

    private String avatarOf(JiraIssuesResponse.User assignee) {
        if (assignee == null || assignee.avatarUrls() == null) {
            return null;
        }
        return assignee.avatarUrls().get(AVATAR_SIZE);
    }
}
