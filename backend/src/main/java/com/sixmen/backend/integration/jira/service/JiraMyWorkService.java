package com.sixmen.backend.integration.jira.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraSprintsResponse;
import com.sixmen.backend.integration.jira.dto.MyWorkIssueResponse;
import com.sixmen.backend.integration.jira.dto.MyWorkResponse;
import com.sixmen.backend.notification.event.JiraBoardUpdated;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 내 담당 이슈 칸반.
 *
 * <p>헤더 요약은 <b>스프린트 전체</b> 기준이고 카드 목록은 <b>내게 할당된 이슈</b>만 담는다.
 * 응답 필드명은 프론트 계약과 1:1이므로 한쪽을 바꾸면 다른 쪽도 고쳐야 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraMyWorkService {

    /** 날짜 계산 기준. Jira의 endDate는 UTC라 그대로 자르면 하루가 어긋난다. */
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private static final Duration MY_WORK_TTL = Duration.ofSeconds(45);

    /**
     * 내 이슈 조회 JQL. <b>팀 공유 토큰 모델</b>이라 {@code currentUser()}(=연결자)가 아니라 요청
     * 멤버의 accountId로 질의한다. accountId는 Jira가 발급한 불투명 식별자라 JQL 주입 위험이 없다.
     *
     * <p><b>{@code statusCategory != Done}을 넣지 않는다.</b> 카드를 Done 열로 드래그한 직후
     * 목록에서 사라지면 칸반의 Done 열이 늘 비게 된다.
     */
    private static String myWorkJql(String accountId) {
        return "sprint in openSprints() AND assignee = \"" + accountId
                + "\" ORDER BY duedate ASC, updated DESC";
    }

    /** 링크까지 함께 받아야 카드의 availability를 추가 호출 없이 계산할 수 있다. */
    private static final String MY_WORK_FIELDS =
            "summary,status,assignee,priority,duedate,updated,issuelinks";

    private static final int MY_WORK_LIMIT = 50;

    private final JiraApiClient apiClient;
    private final JiraBoardAccessGuard accessGuard;
    private final SingleFlightCache cache;
    private final JiraMemberAccountResolver accountResolver;
    private final DashboardEventBus eventBus;

    public MyWorkResponse myWork(Long userId, long boardId) {
        long workspaceId = accessGuard.assertAccessible(userId, boardId).workspaceId();
        // SWR: 만료돼도 옛 값을 즉시 주고 뒤에서 갱신한다(첫 페인트를 블로킹하지 않는다).
        // 재적재 값이 실제로 바뀌었을 때만 SSE로 알린다 — 웹훅이 누락돼도 화면이 최신으로 수렴한다.
        return cache.loadStaleWhileRevalidate(
                cacheKey(userId, boardId), MY_WORK_TTL, new TypeReference<>() {
                },
                () -> loadMyWork(userId, boardId),
                () -> eventBus.publish(new JiraBoardUpdated(workspaceId, boardId, "revalidated", Instant.now())));
    }

    /** 상태 변경 후 카드가 즉시 갱신되도록 캐시를 비운다. */
    public void evict(Long userId, long boardId) {
        cache.evict(cacheKey(userId, boardId));
    }

    static String cacheKey(Long userId, long boardId) {
        // 내 작업도 보드 단위 사용자 뷰다. 기존 위젯 캐시(jira:w:{userId}:{boardId}:{view})와 같은
        // 네임스페이스에 view 이름만 더해 붙인다.
        return "jira:w:" + userId + ":" + boardId + ":my-work";
    }

    private MyWorkResponse loadMyWork(Long userId, long boardId) {
        List<JiraSprintsResponse.Sprint> sprints = apiClient.activeSprints(userId, boardId).sprintsOrEmpty();
        if (sprints.isEmpty()) {
            // 진행 중인 스프린트가 없는 정상 상태다. 오류가 아니다.
            return MyWorkResponse.withoutSprint();
        }

        JiraSprintsResponse.Sprint sprint = sprints.getFirst();
        List<JiraIssuesResponse.Issue> allIssues = apiClient.allSprintIssues(userId, sprint.id());

        // 팀 공유 토큰이라 요청 멤버의 accountId로 "내 이슈"를 좁힌다. 해석 실패(email 불일치·없음)면
        // 스프린트 요약은 유지하되 내 카드는 빈 목록으로 둔다(수동 매핑 여지).
        var accountId = accountResolver.resolveAccountId(userId);
        List<MyWorkIssueResponse> myIssues = accountId.isPresent()
                ? apiClient.boardIssues(userId, boardId, myWorkJql(accountId.get()), MY_WORK_FIELDS, MY_WORK_LIMIT)
                        .issuesOrEmpty().stream()
                        .map(MyWorkIssueResponse::from)
                        .toList()
                : List.of();

        return new MyWorkResponse(toSummary(sprint, allIssues), myIssues);
    }

    private MyWorkResponse.SprintSummary toSummary(
            JiraSprintsResponse.Sprint sprint, List<JiraIssuesResponse.Issue> issues
    ) {
        int done = (int) issues.stream().filter(JiraIssueMapper::isDone).count();
        return new MyWorkResponse.SprintSummary(
                sprint.name(),
                toLocalDate(sprint.endDate()),
                remainingDays(sprint.endDate()),
                issues.size(),
                done);
    }

    /** 프론트 계약은 {@code yyyy-MM-dd}다. Jira는 시각까지 준다. */
    private String toLocalDate(String endDate) {
        LocalDate parsed = parseEndDate(endDate);
        return parsed == null ? null : parsed.toString();
    }

    private Integer remainingDays(String endDate) {
        LocalDate end = parseEndDate(endDate);
        return end == null ? null : (int) ChronoUnit.DAYS.between(LocalDate.now(ZONE), end);
    }

    private LocalDate parseEndDate(String endDate) {
        if (endDate == null || endDate.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(endDate).atZoneSameInstant(ZONE).toLocalDate();
        } catch (DateTimeParseException e) {
            log.warn("스프린트 종료일을 해석하지 못했습니다: endDate={}", endDate);
            return null;
        }
    }
}
