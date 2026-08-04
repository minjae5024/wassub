package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jira.client.dto.JiraWebhookPayload;
import com.sixmen.backend.integration.jira.entity.JiraWorkspaceConnection;
import com.sixmen.backend.integration.jira.repository.JiraWorkspaceConnectionRepository;
import com.sixmen.backend.notification.event.JiraBoardUpdated;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 웹훅 수신 처리. <b>팀(workspace) 단위</b>다.
 *
 * <p>이벤트 페이로드로 DB를 고치지 않고 <b>캐시를 비우는 신호</b>로만 쓴다. 데이터는 다음 요청 때
 * REST로 다시 가져온다. 이벤트가 유실돼도 폴백 폴링으로 자동 복구된다.
 *
 * <p><b>무효화 대상</b>: 팀 위젯(sprint·activity·due)은 workspace 키로, 이슈 상세는 workspace+issueKey로,
 * <b>my-work는 워크스페이스 멤버 전원의 개인화 키</b>({@code jira:w:{userId}:{boardId}:my-work})를 각각
 * 비운다. 모두 <b>stale 백업까지 함께 지운다</b>({@code evictIncludingStale}) — 웹훅은 "이미 바뀐 걸
 * 아는" 신호라, 다음 SSE 재조회가 stale을 거쳐 두 번 왕복하지 않고 곧바로 fresh를 받게 한다.
 */
@Slf4j
@Service
public class JiraWebhookReceiver {

    private static final List<String> WIDGETS = List.of("sprint", "activity", "due");
    private static final Duration BOARD_MAP_TTL = Duration.ofMinutes(30);

    private final JiraWorkspaceConnectionRepository connectionRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final JiraApiClient apiClient;
    private final SingleFlightCache cache;
    private final JiraEventLogService eventLogService;
    private final ObjectMapper objectMapper;
    private final DashboardEventBus eventBus;

    public JiraWebhookReceiver(
            JiraWorkspaceConnectionRepository connectionRepository,
            WorkspaceMemberRepository memberRepository,
            JiraApiClient apiClient,
            SingleFlightCache cache,
            JiraEventLogService eventLogService,
            @Qualifier("cacheObjectMapper") ObjectMapper objectMapper,
            DashboardEventBus eventBus
    ) {
        this.connectionRepository = connectionRepository;
        this.memberRepository = memberRepository;
        this.apiClient = apiClient;
        this.cache = cache;
        this.eventLogService = eventLogService;
        this.objectMapper = objectMapper;
        this.eventBus = eventBus;
    }

    /** 토큰이 유효한지 확인한다. 컨트롤러가 즉시 200을 돌려주기 전에 호출한다. */
    @Transactional(readOnly = true)
    public boolean isKnownToken(String token) {
        return token != null && !token.isBlank()
                && connectionRepository.existsByWebhookToken(token);
    }

    /**
     * 수신 후처리 — 이벤트 로그 적재 + 캐시 무효화. 비동기로 돈다(Jira는 응답이 느리면 실패로 간주).
     */
    @Async
    public void handle(String token, String rawPayload) {
        JiraWorkspaceConnection connection = connectionRepository.findByWebhookToken(token).orElse(null);
        if (connection == null) {
            return;
        }
        Long workspaceId = connection.getWorkspaceId();

        // 파싱에 실패하면 null로 남는다 → 아래에서 전체 무효화(fail-open).
        String eventProjectKey = null;
        String eventIssueKey = null;
        String webhookEvent = null;
        try {
            JiraWebhookPayload payload = objectMapper.readValue(rawPayload, JiraWebhookPayload.class);
            eventProjectKey = payload.projectKey();
            eventIssueKey = payload.issueKey();
            webhookEvent = payload.webhookEvent();
            eventLogService.record(workspaceId, payload);
        } catch (Exception e) {
            log.warn("웹훅 페이로드를 이벤트 로그로 적재하지 못했습니다.", e);
        }
        evictCaches(workspaceId, eventProjectKey, eventIssueKey, webhookEvent);
    }

    private void evictCaches(Long workspaceId, String eventProjectKey, String eventIssueKey, String webhookEvent) {
        List<Long> affectedBoards = new ArrayList<>();
        try {
            // 이슈 상세는 이슈 키로 정확히 짚는다(팀 공유라 workspace 키).
            if (eventIssueKey != null) {
                cache.evict(JiraIssueDetailService.cacheKey(workspaceId, eventIssueKey));
            }

            // my-work는 개인화 키라 멤버 userId를 알아야 비운다. 대량 편집이 아니면 멤버 수는 작다.
            List<Long> memberIds = memberRepository.findAllByWorkspaceId(workspaceId).stream()
                    .map(member -> member.getUserId())
                    .toList();

            for (TrackedBoard board : trackedBoards(workspaceId)) {
                if (!affects(board, eventProjectKey)) {
                    continue;
                }
                for (String widget : WIDGETS) {
                    cache.evictIncludingStale("jira:w:" + workspaceId + ":" + board.boardId() + ":" + widget);
                }
                // my-work(칸반)를 멤버별로 비운다 → SSE 재조회 때 45초 TTL을 기다리지 않고 최신을 받는다.
                for (Long memberId : memberIds) {
                    cache.evictIncludingStale(JiraMyWorkService.cacheKey(memberId, board.boardId()));
                }
                affectedBoards.add(board.boardId());
            }
            if (affectedBoards.isEmpty()) {
                log.debug("추적 중인 보드와 무관한 이벤트라 무효화를 건너뜁니다: projectKey={}", eventProjectKey);
            }
        } catch (RuntimeException e) {
            log.warn("웹훅 캐시 무효화에 실패했습니다. TTL 만료로 갱신됩니다.", e);
        }

        // 발행은 evict와 분리한다 — evict 예외가 SSE 알림을 막지 않게. 무효화한 보드마다 "바뀌었다"를 알린다.
        for (Long boardId : affectedBoards) {
            try {
                eventBus.publish(new JiraBoardUpdated(workspaceId, boardId, webhookEvent, Instant.now()));
            } catch (RuntimeException e) {
                log.warn("SSE 이벤트 발행에 실패했습니다: workspaceId={}, boardId={}", workspaceId, boardId, e);
            }
        }
    }

    /**
     * 이 이벤트가 해당 보드의 캐시를 낡게 만드는가. <b>모르면 무효화한다(fail-open).</b>
     */
    private boolean affects(TrackedBoard board, String eventProjectKey) {
        return eventProjectKey == null
                || board.projectKey() == null
                || eventProjectKey.equals(board.projectKey());
    }

    /**
     * 무효화 대상 보드 목록(+projectKey). 팀 토큰으로 조회해야 하므로 workspace의 대표 멤버 userId로
     * {@link JiraApiClient}를 호출한다. 보드 구성은 잘 안 바뀌므로 별도로 길게 캐시한다.
     */
    private List<TrackedBoard> trackedBoards(Long workspaceId) {
        return cache.getOrLoad(
                "jira:map:tracked-boards:" + workspaceId, BOARD_MAP_TTL, new TypeReference<>() {
                },
                () -> {
                    Long principalUserId = memberRepository.findFirstByWorkspaceId(workspaceId)
                            .map(member -> member.getUserId())
                            .orElse(null);
                    if (principalUserId == null) {
                        return List.of();
                    }
                    return apiClient.boards(principalUserId).boardsOrEmpty().stream()
                            .map(board -> new TrackedBoard(
                                    board.id(),
                                    board.location() == null ? null : board.location().projectKey()))
                            .toList();
                });
    }

    /** 캐시에 저장하는 보드 요약. 프로젝트가 없는 보드도 있어 {@code projectKey}는 null일 수 있다. */
    public record TrackedBoard(Long boardId, String projectKey) {
    }
}
