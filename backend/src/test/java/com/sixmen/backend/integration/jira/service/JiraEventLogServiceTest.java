package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jira.client.dto.JiraWebhookPayload;
import com.sixmen.backend.integration.jira.entity.JiraIssueEvent;
import com.sixmen.backend.integration.jira.repository.JiraIssueEventRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * 이벤트 로그 축적. (5단계)
 *
 * <p>웹훅 페이로드는 <b>실제 전달을 검증하지 못한 상태</b>라(공인 HTTPS 주소 없음), 형태가 조금
 * 달라도 수신이 실패하지 않는지를 함께 확인한다. 웹훅 응답이 실패하면 Jira가 재전송·비활성
 * 처리를 하므로 파싱 실패로 500을 내면 안 된다.
 */
@DataJpaTest
@ActiveProfiles("test")
@Import(JiraEventLogService.class)
class JiraEventLogServiceTest {

    private static final Long OWNER_ID = 1L;
    private static final Long OTHER_OWNER_ID = 2L;

    @Autowired
    private JiraEventLogService eventLogService;
    @Autowired
    private JiraIssueEventRepository eventRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private JiraWebhookPayload parse(String json) throws Exception {
        return objectMapper.readValue(json, JiraWebhookPayload.class);
    }

    @BeforeEach
    void setUp() {
        eventRepository.deleteAll();
    }

    @Test
    @DisplayName("상태 변경 이벤트에서 변경자·필드·전후 값을 뽑아 저장한다")
    void recordsStatusChange() throws Exception {
        eventLogService.record(OWNER_ID, parse("""
                {
                  "webhookEvent": "jira:issue_updated",
                  "timestamp": 1753000000000,
                  "issue": {
                    "key": "S15P11A502-4",
                    "fields": { "summary": "로그인 페이지", "project": { "key": "S15P11A502" } }
                  },
                  "user": { "accountId": "acc-1", "displayName": "이민재" },
                  "changelog": {
                    "items": [
                      { "field": "status", "fromString": "진행 중", "toString": "완료" }
                    ]
                  }
                }
                """));

        List<JiraIssueEvent> events = eventRepository.findAll();
        assertThat(events).hasSize(1);
        JiraIssueEvent event = events.getFirst();
        assertThat(event.getWorkspaceId()).isEqualTo(OWNER_ID);
        assertThat(event.getProjectKey()).isEqualTo("S15P11A502");
        assertThat(event.getIssueKey()).isEqualTo("S15P11A502-4");
        assertThat(event.getIssueSummary()).isEqualTo("로그인 페이지");
        assertThat(event.getActorName()).isEqualTo("이민재");
        assertThat(event.getChangeField()).isEqualTo("status");
        assertThat(event.getFromValue()).isEqualTo("진행 중");
        assertThat(event.getToValue()).isEqualTo("완료");
        assertThat(event.getOccurredAt()).isEqualTo(Instant.ofEpochMilli(1753000000000L));
    }

    @Test
    @DisplayName("한 번에 여러 필드가 바뀌면 필드마다 한 건씩 쌓는다")
    void recordsOneEventPerChangedField() throws Exception {
        eventLogService.record(OWNER_ID, parse("""
                {
                  "webhookEvent": "jira:issue_updated",
                  "issue": { "key": "S15P11A502-4", "fields": { "project": { "key": "S15P11A502" } } },
                  "user": { "displayName": "이민재" },
                  "changelog": {
                    "items": [
                      { "field": "status", "fromString": "할 일", "toString": "진행 중" },
                      { "field": "assignee", "fromString": null, "toString": "강기호" }
                    ]
                  }
                }
                """));

        assertThat(eventRepository.findAll())
                .extracting(JiraIssueEvent::getChangeField)
                .containsExactlyInAnyOrder("status", "assignee");
    }

    @Test
    @DisplayName("코멘트 이벤트는 changelog가 없어도 1건으로 남기고 작성자를 뽑는다")
    void recordsCommentEvent() throws Exception {
        eventLogService.record(OWNER_ID, parse("""
                {
                  "webhookEvent": "comment_created",
                  "issue": { "key": "S15P11A502-9", "fields": { "project": { "key": "S15P11A502" } } },
                  "comment": { "author": { "displayName": "김민우" } }
                }
                """));

        List<JiraIssueEvent> events = eventRepository.findAll();
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().getActorName()).isEqualTo("김민우");
        assertThat(events.getFirst().getChangeField()).isNull();
        assertThat(events.getFirst().getEventType()).isEqualTo("comment_created");
    }

    @Test
    @DisplayName("이슈·프로젝트 정보가 없는 이벤트는 건너뛴다 (예외를 던지지 않는다)")
    void skipsEventWithoutIssue() throws Exception {
        eventLogService.record(OWNER_ID, parse("""
                { "webhookEvent": "some_other_event" }
                """));

        assertThat(eventRepository.findAll()).isEmpty();
    }

    @Test
    @DisplayName("모르는 필드가 있어도 파싱에 실패하지 않는다")
    void toleratesUnknownFields() throws Exception {
        eventLogService.record(OWNER_ID, parse("""
                {
                  "webhookEvent": "jira:issue_updated",
                  "brandNewField": { "nested": true },
                  "issue": { "key": "S15P11A502-4", "fields": { "project": { "key": "S15P11A502" } } }
                }
                """));

        assertThat(eventRepository.findAll()).hasSize(1);
    }

    @Test
    @DisplayName("timestamp가 없으면 수신 시각으로 대체한다")
    void fallsBackToNowWhenTimestampMissing() throws Exception {
        Instant before = Instant.now().minusSeconds(1);

        eventLogService.record(OWNER_ID, parse("""
                {
                  "webhookEvent": "jira:issue_updated",
                  "issue": { "key": "S15P11A502-4", "fields": { "project": { "key": "S15P11A502" } } }
                }
                """));

        assertThat(eventRepository.findAll().getFirst().getOccurredAt()).isAfter(before);
    }

    @Test
    @DisplayName("최근 이벤트를 최신순으로 제한 개수만큼 돌려준다")
    void returnsRecentEventsNewestFirst() {
        for (int i = 0; i < 5; i++) {
            eventRepository.save(JiraIssueEvent.builder()
                    .workspaceId(OWNER_ID)
                    .projectKey("PRJ").issueKey("PRJ-" + i).eventType("jira:issue_updated")
                    .occurredAt(Instant.now().minusSeconds(100 - i))
                    .build());
        }

        List<JiraIssueEvent> recent = eventLogService.recentEvents(OWNER_ID, "PRJ", 3);

        assertThat(recent).hasSize(3);
        assertThat(recent).extracting(JiraIssueEvent::getIssueKey)
                .containsExactly("PRJ-4", "PRJ-3", "PRJ-2");
    }

    @Test
    @DisplayName("다른 프로젝트의 이벤트는 섞이지 않는다")
    void separatesEventsByProject() {
        eventRepository.save(JiraIssueEvent.builder()
                .workspaceId(OWNER_ID)
                .projectKey("A").issueKey("A-1").eventType("e").occurredAt(Instant.now()).build());
        eventRepository.save(JiraIssueEvent.builder()
                .workspaceId(OWNER_ID)
                .projectKey("B").issueKey("B-1").eventType("e").occurredAt(Instant.now()).build());

        assertThat(eventLogService.recentEvents(OWNER_ID, "A", 10)).hasSize(1);
        assertThat(eventLogService.countFor(OWNER_ID, "A")).isEqualTo(1);
    }

    @Test
    @DisplayName("★ 같은 프로젝트 키의 이벤트도 연동 소유자별로 분리된다")
    void separatesEventsByOwner() {
        eventRepository.save(JiraIssueEvent.builder()
                .workspaceId(OWNER_ID)
                .projectKey("PROJ").issueKey("PROJ-1").eventType("e")
                .occurredAt(Instant.now()).build());
        eventRepository.save(JiraIssueEvent.builder()
                .workspaceId(OTHER_OWNER_ID)
                .projectKey("PROJ").issueKey("PROJ-2").eventType("e")
                .occurredAt(Instant.now()).build());

        assertThat(eventLogService.recentEvents(OWNER_ID, "PROJ", 10))
                .extracting(JiraIssueEvent::getIssueKey)
                .containsExactly("PROJ-1");
        assertThat(eventLogService.countFor(OWNER_ID, "PROJ")).isEqualTo(1);
    }

    @Test
    @DisplayName("보존 기간이 지난 이벤트만 정리한다")
    void purgesOnlyOldEvents() {
        eventRepository.save(JiraIssueEvent.builder()
                .workspaceId(OWNER_ID)
                .projectKey("PRJ").issueKey("OLD").eventType("e")
                .occurredAt(Instant.now().minus(java.time.Duration.ofDays(40))).build());
        eventRepository.save(JiraIssueEvent.builder()
                .workspaceId(OWNER_ID)
                .projectKey("PRJ").issueKey("NEW").eventType("e")
                .occurredAt(Instant.now()).build());

        assertThat(eventLogService.purgeOldEvents()).isEqualTo(1);
        assertThat(eventRepository.findAll())
                .extracting(JiraIssueEvent::getIssueKey).containsExactly("NEW");
    }
}
