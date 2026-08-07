package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.client.dto.JiraWebhookPayload;
import com.sixmen.backend.integration.jira.entity.JiraIssueEvent;
import com.sixmen.backend.integration.jira.repository.JiraIssueEventRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 이벤트 로그 축적·조회. (위젯-구현-계획 5단계)
 *
 * <p>웹훅 페이로드를 그대로 쌓아 W4 활동 피드의 원천으로 쓴다. "누가 무엇을 어떻게 바꿨는지"는
 * REST로 얻을 수 없고 {@code changelog}에만 있다.
 *
 * <p><b>이 로그로 위젯 데이터를 대체하지는 않는다.</b> 스프린트·칸반은 여전히 REST가 진실이고,
 * 이벤트는 활동 피드에만 쓰인다(§1의 원칙).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraEventLogService {

    /** 보존 기간. 활동 피드는 최근 것만 보므로 길게 둘 이유가 없다. */
    private static final Duration RETENTION = Duration.ofDays(30);

    private final JiraIssueEventRepository eventRepository;

    /**
     * 웹훅 페이로드를 이벤트로 변환해 저장한다.
     *
     * <p>changelog에 여러 필드가 한 번에 담겨 오면 <b>필드마다 한 건씩</b> 쌓는다. 활동 피드는
     * "무엇이 바뀌었는지"를 줄 단위로 보여주기 때문이다.
     *
     * <p>changelog가 없는 이벤트(코멘트 등)도 1건으로 남긴다 — 활동이 있었다는 사실 자체가
     * 피드의 정보다.
     */
    @Transactional
    public void record(Long workspaceId, JiraWebhookPayload payload) {
        if (workspaceId == null || workspaceId <= 0) {
            throw new IllegalArgumentException("workspaceId는 양수여야 합니다.");
        }
        String projectKey = payload.projectKey();
        String issueKey = payload.issueKey();
        if (projectKey == null || issueKey == null) {
            // 이슈와 무관한 이벤트이거나 형태가 예상과 다르다. 수신 자체는 성공으로 둔다.
            log.debug("이벤트에 프로젝트/이슈 정보가 없어 건너뜁니다: event={}", payload.webhookEvent());
            return;
        }

        Instant occurredAt = payload.timestamp() == null
                ? Instant.now()
                : Instant.ofEpochMilli(payload.timestamp());

        List<JiraIssueEvent> events = new ArrayList<>();
        List<JiraWebhookPayload.Item> items = payload.changelog() == null
                ? List.of()
                : payload.changelog().itemsOrEmpty();

        if (items.isEmpty()) {
            events.add(newEvent(workspaceId, payload, projectKey, issueKey, occurredAt, null, null, null));
        } else {
            for (JiraWebhookPayload.Item item : items) {
                events.add(newEvent(workspaceId, payload, projectKey, issueKey, occurredAt,
                        item.field(), item.from(), item.to()));
            }
        }

        eventRepository.saveAll(events);
    }

    /**
     * 프로젝트의 최근 이벤트.
     */
    @Transactional(readOnly = true)
    public List<JiraIssueEvent> recentEvents(Long workspaceId, String projectKey, int limit) {
        return eventRepository.findByWorkspaceIdAndProjectKeyOrderByOccurredAtDesc(
                workspaceId, projectKey, Limit.of(limit));
    }

    @Transactional(readOnly = true)
    public long countFor(Long workspaceId, String projectKey) {
        return eventRepository.countByWorkspaceIdAndProjectKey(workspaceId, projectKey);
    }

    /**
     * 보존 기간이 지난 이벤트를 지운다. 스케줄러가 하루 1회 호출한다.
     */
    @Transactional
    public int purgeOldEvents() {
        int deleted = eventRepository.deleteOlderThan(Instant.now().minus(RETENTION));
        if (deleted > 0) {
            log.info("오래된 Jira 이벤트 {}건을 정리했습니다.", deleted);
        }
        return deleted;
    }

    private JiraIssueEvent newEvent(Long workspaceId, JiraWebhookPayload payload, String projectKey,
                                    String issueKey, Instant occurredAt, String field, String from,
                                    String to) {
        return JiraIssueEvent.builder()
                .workspaceId(workspaceId)
                .projectKey(projectKey)
                .issueKey(issueKey)
                .issueSummary(truncate(payload.summary(), 512))
                .eventType(payload.webhookEvent() == null ? "unknown" : payload.webhookEvent())
                .actorName(truncate(payload.actorName(), 255))
                .changeField(truncate(field, 128))
                .fromValue(truncate(from, 512))
                .toValue(truncate(to, 512))
                .occurredAt(occurredAt)
                .build();
    }

    /** Jira의 값 길이에 상한이 없어(설명 전문이 실리는 필드도 있다) 컬럼 길이에 맞춰 자른다. */
    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
