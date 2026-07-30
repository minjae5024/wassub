package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jira.client.dto.JiraWebhookPayload;
import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.jira.repository.JiraConnectionDetailRepository;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 웹훅 수신 처리.
 *
 * <p>이벤트 페이로드로 우리 DB를 고치지 않는다. <b>캐시를 비우는 신호로만</b> 쓰고 데이터는 다음
 * 요청 때 REST로 다시 가져온다(위젯-구현-계획 §1의 무효화 방식).
 *
 * <p>이렇게 하면 이벤트가 유실돼도 폴백 폴링으로 자동 복구되고, Jira 데이터의 복제본을 유지할
 * 필요가 없다.
 *
 * <p><b>무관한 프로젝트의 이벤트는 걸러낸다.</b> 연동 계정은 팀 프로젝트 외의 이슈도 볼 수 있어
 * 그쪽 이벤트까지 들어온다. 그대로 두면 이벤트 하나마다 전체 보드 캐시를 비우고 다음 요청이
 * 다시 Jira를 호출한다 — 호출량을 줄이려고 넣은 캐시가 오히려 헛돈다.
 *
 * <p>거르는 위치를 <b>등록 시 JQL이 아니라 수신 시점</b>으로 잡았다. JQL 필터는 등록 시점에
 * 고정돼 30일 주기 갱신 전까지 바뀌지 않으므로, 사용자가 새 보드에 참여하면 그 이벤트가
 * <b>조용히</b> 오지 않게 된다. 수신 측에서 거르면 보드 목록 캐시(30분)만 지나면 자동으로
 * 반영된다.
 *
 * <p><b>무효화 대상</b>은 두 종류다.
 * <ul>
 *   <li><b>보드 단위</b> — 위젯(sprint·activity·due)과 내 작업 칸반. 이벤트의 프로젝트와 보드의
 *       프로젝트를 대조해 <b>영향받는 보드만</b> 비운다</li>
 *   <li><b>이슈 단위</b> — 이슈 상세. 이벤트가 이슈 키를 주므로 <b>그 한 건만</b> 정확히 비운다.
 *       보드·프로젝트 필터를 거치지 않는다 — 추적 보드 밖의 이슈라도 사용자가 상세를 열어 뒀을
 *       수 있고, 키가 정확하므로 과잉 무효화가 아니다</li>
 * </ul>
 */
@Slf4j
@Service
public class JiraWebhookReceiver {

    private static final List<String> WIDGETS = List.of("sprint", "activity", "due");

    /** 보드 구성은 거의 바뀌지 않으므로 위젯 캐시보다 훨씬 길게 잡는다. */
    private static final Duration BOARD_MAP_TTL = Duration.ofMinutes(30);

    private final JiraConnectionDetailRepository detailRepository;
    private final JiraApiClient apiClient;
    private final SingleFlightCache cache;
    private final JiraEventLogService eventLogService;
    private final ObjectMapper objectMapper;

    public JiraWebhookReceiver(
            JiraConnectionDetailRepository detailRepository,
            JiraApiClient apiClient,
            SingleFlightCache cache,
            JiraEventLogService eventLogService,
            @Qualifier("cacheObjectMapper") ObjectMapper objectMapper
    ) {
        this.detailRepository = detailRepository;
        this.apiClient = apiClient;
        this.cache = cache;
        this.eventLogService = eventLogService;
        this.objectMapper = objectMapper;
    }

    /**
     * 토큰이 유효한지 확인한다. 컨트롤러가 즉시 200을 돌려주기 전에 호출한다.
     */
    @Transactional(readOnly = true)
    public boolean isKnownToken(String token) {
        return token != null && !token.isBlank()
                && detailRepository.existsByWebhookToken(token);
    }

    /**
     * 해당 연동이 보는 보드들의 위젯 캐시를 비운다.
     *
     * <p>이벤트 종류별로 세분화하지 않고 <b>전체 무효화</b>한다. 팀 규모에서는 이쪽이 단순하고
     * 안전하며, 잘못 남겨둔 캐시로 화면이 어긋나는 것보다 한 번 더 조회하는 편이 낫다.
     *
     * <p>컨트롤러 응답과 분리해 비동기로 돈다 — Jira는 웹훅 응답이 느리면 재전송·실패 처리를
     * 하므로 수신 즉시 200을 돌려줘야 한다.
     */
    /**
     * 수신 후처리 — 이벤트 로그 적재 + 캐시 무효화.
     *
     * <p>컨트롤러 응답과 분리해 비동기로 돈다. Jira는 웹훅 응답이 느리면 전달 실패로 간주하므로
     * 수신 즉시 200을 돌려줘야 한다.
     *
     * <p>둘은 서로 독립적이다. 로그 적재가 실패해도 캐시는 비운다 — 화면 갱신이 우선이다.
     */
    @Async
    public void handle(String token, String rawPayload) {
        JiraConnectionDetail detail = detailRepository.findByWebhookToken(token).orElse(null);
        if (detail == null) {
            return;
        }
        // 파싱에 실패하면 null로 남는다 → 아래에서 전체 무효화(fail-open)한다.
        String eventProjectKey = null;
        String eventIssueKey = null;
        try {
            JiraWebhookPayload payload = objectMapper.readValue(rawPayload, JiraWebhookPayload.class);
            eventProjectKey = payload.projectKey();
            eventIssueKey = payload.issueKey();
            eventLogService.record(detail.getOwnerId(), payload);
        } catch (Exception e) {
            // 페이로드 형태가 예상과 달라도 캐시 무효화는 계속한다.
            log.warn("웹훅 페이로드를 이벤트 로그로 적재하지 못했습니다.", e);
        }
        evictCaches(detail, eventProjectKey, eventIssueKey);
    }

    // 같은 빈 안에서 호출되므로 @Transactional을 붙여도 프록시를 타지 않는다.
    // 리포지토리 조회는 스스로 트랜잭션을 열고, 나머지는 캐시 연산이라 필요하지 않다.
    private void evictCaches(JiraConnectionDetail detail, String eventProjectKey, String eventIssueKey) {
        try {
            Long ownerId = detail.getOwnerId();

            // 이슈 상세는 이슈 키로 정확히 짚을 수 있다. 보드·프로젝트와 무관하게 그 한 건만 비운다.
            // 사용자가 볼 수 있는 이슈면 추적 보드 밖이어도 상세를 열어 뒀을 수 있다.
            if (eventIssueKey != null) {
                cache.evict(JiraIssueDetailService.cacheKey(ownerId, eventIssueKey));
            }

            int evicted = 0;
            for (TrackedBoard board : trackedBoards(ownerId)) {
                if (!affects(board, eventProjectKey)) {
                    continue;
                }
                for (String widget : WIDGETS) {
                    cache.evict("jira:w:" + ownerId + ":" + board.boardId() + ":" + widget);
                }
                // 내 작업 칸반도 같은 보드 단위라 함께 비운다. 키 형식은 그쪽 서비스가 소유한다.
                cache.evict(JiraMyWorkService.cacheKey(ownerId, board.boardId()));
                evicted++;
            }
            if (evicted == 0) {
                log.debug("추적 중인 보드와 무관한 이벤트라 무효화를 건너뜁니다: projectKey={}", eventProjectKey);
            }
        } catch (RuntimeException e) {
            // 무효화 실패는 화면을 깨뜨리지 않는다. TTL이 지나면 자연히 갱신된다.
            log.warn("웹훅 캐시 무효화에 실패했습니다. TTL 만료로 갱신됩니다.", e);
        }
    }

    /**
     * 이 이벤트가 해당 보드의 캐시를 낡게 만드는가.
     *
     * <p><b>모르면 무효화한다(fail-open).</b> 이벤트의 프로젝트를 알 수 없거나 보드의 프로젝트가
     * 비어 있으면 대상으로 본다. 잘못 비우면 한 번 더 조회할 뿐이지만, 잘못 건너뛰면 화면이
     * <b>조용히</b> 낡는다 — 웹훅에서 가장 알아채기 어려운 실패다.
     */
    private boolean affects(TrackedBoard board, String eventProjectKey) {
        return eventProjectKey == null
                || board.projectKey() == null
                || eventProjectKey.equals(board.projectKey());
    }

    /**
     * 무효화 대상 보드와 그 보드가 속한 프로젝트.
     *
     * <p>보드 구성은 거의 바뀌지 않는데 이벤트는 자주 오므로 <b>별도로 길게 캐시한다.</b>
     * 이걸 매번 조회하면 이슈를 연달아 수정할 때 이벤트 수만큼 Jira를 호출하게 되어, 호출량을
     * 줄이려고 도입한 캐시의 취지가 무너진다.
     *
     * <p>projectKey는 <b>같은 boards 응답에 이미 들어 있다.</b> 따로 호출하지 않는다.
     */
    private List<TrackedBoard> trackedBoards(Long ownerId) {
        return cache.getOrLoad(
                "jira:map:tracked-boards:" + ownerId, BOARD_MAP_TTL, new TypeReference<>() {
                },
                () -> apiClient.boards(ownerId).boardsOrEmpty().stream()
                        .map(board -> new TrackedBoard(
                                board.id(),
                                board.location() == null ? null : board.location().projectKey()))
                        .toList());
    }

    /**
     * 캐시에 저장하는 보드 요약. 프로젝트가 없는 보드도 있어 {@code projectKey}는 null일 수 있다.
     */
    public record TrackedBoard(Long boardId, String projectKey) {
    }
}
