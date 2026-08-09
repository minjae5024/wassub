package com.sixmen.backend.integration.gitlab.webhook;

import static com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt.Outcome.ACCEPTED;
import static com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt.Outcome.DUPLICATE;
import static com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt.Outcome.IGNORED_EVENT;
import static com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt.Outcome.INVALID_PAYLOAD;
import static com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt.Outcome.INVALID_SECRET;
import static com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt.Outcome.UNKNOWN_PROJECT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt;
import com.sixmen.backend.integration.jira.service.JiraMergedIssueTransitionService;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.notification.event.GitLabMergeRequestEvent;
import com.sixmen.backend.notification.event.GitLabNoteEvent;
import com.sixmen.backend.notification.event.WorkspaceEvent;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;

@ExtendWith(MockitoExtension.class)
class GitLabWebhookReceiverTest {

    private static final String MR = """
            {"project":{"id":502},"object_attributes":{"iid":42,"action":"update"}}
            """;
    private static final String NOTE = """
            {"project":{"id":502},
             "object_attributes":{"id":2686001,"action":"create","noteable_type":"MergeRequest"},
             "merge_request":{"iid":42}}
            """;
    private static final String ISSUE_NOTE = """
            {"project":{"id":502},
             "object_attributes":{"id":7,"action":"create","noteable_type":"Issue"}}
            """;

    @Mock private WorkspaceToolConnectionRepository connectionRepository;
    @Mock private GitLabWebhookDeduplicator deduplicator;
    @Mock private OAuthTokenCipher cipher;
    @Mock private DashboardEventBus eventBus;
    @Mock private com.sixmen.backend.ai.review.service.AiReviewDispatcher aiReviewDispatcher;
    @Mock private JiraMergedIssueTransitionService jiraTransitionService;
    private final java.util.List<Object> publishedEvents = new java.util.ArrayList<>();
    private GitLabWebhookReceiver receiver;
    private WorkspaceToolConnection connection;

    @BeforeEach
    void setUp() {
        receiver = new GitLabWebhookReceiver(new ObjectMapper(), connectionRepository, deduplicator, cipher,
                eventBus, aiReviewDispatcher, publishedEvents::add, jiraTransitionService);
        connection = connection(502L, 41L);
        connection.configureGitLabWebhook(881L, "https://hooks.example.test/api/gitlab/webhooks", "enc-secret");
        lenient().when(connectionRepository.findByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, "lab.ssafy.com", "502")).thenReturn(Optional.of(connection));
        lenient().when(cipher.decrypt("enc-secret")).thenReturn("workspace-secret");
    }

    @Test
    @DisplayName("MR Hook은 워크스페이스 secret으로 검증하고 gitlab.merge_request를 발행한다")
    void acceptsMergeRequestHookAndPublishes() {
        when(deduplicator.markFirst("502:key-1")).thenReturn(true);

        GitLabWebhookReceipt receipt = receiver.receive("Merge Request Hook", "workspace-secret", "key-1", "uuid", MR);

        assertThat(receipt.outcome()).isEqualTo(ACCEPTED);
        ArgumentCaptor<WorkspaceEvent> captor = ArgumentCaptor.forClass(WorkspaceEvent.class);
        verify(eventBus).publish(captor.capture());
        GitLabMergeRequestEvent event = (GitLabMergeRequestEvent) captor.getValue();
        assertThat(event.workspaceId()).isEqualTo(41L);
        assertThat(event.projectId()).isEqualTo(502L);
        assertThat(event.mrIid()).isEqualTo(42L);
        assertThat(event.action()).isEqualTo("update");
    }

    @Test
    @DisplayName("action=open인 MR Hook만 Mattermost 알림용 GitLabMergeRequestOpenedEvent를 발행한다")
    void publishesOpenedEvent_onlyForOpenAction() {
        String openMr = """
                {"project":{"id":502},
                 "user":{"id":9,"name":"홍길동"},
                 "object_attributes":{"iid":42,"action":"open","title":"로그인 기능 추가",
                                      "url":"https://lab.ssafy.com/mr/42"},
                 "assignees":[{"id":3,"name":"김담당"}]}
                """;
        when(deduplicator.markFirst("502:open-1")).thenReturn(true);

        receiver.receive("Merge Request Hook", "workspace-secret", "open-1", "uuid", openMr);

        assertThat(publishedEvents).hasSize(1);
        com.sixmen.backend.integration.gitlab.webhook.event.GitLabMergeRequestOpenedEvent event =
                (com.sixmen.backend.integration.gitlab.webhook.event.GitLabMergeRequestOpenedEvent)
                        publishedEvents.getFirst();
        assertThat(event.workspaceId()).isEqualTo(41L);
        assertThat(event.payload().objectAttributes().title()).isEqualTo("로그인 기능 추가");
        assertThat(event.payload().user().name()).isEqualTo("홍길동");
        assertThat(event.payload().assignees()).extracting("name").containsExactly("김담당");
    }

    @Test
    @DisplayName("action=update인 MR Hook은 Mattermost 알림 이벤트를 발행하지 않는다")
    void doesNotPublishOpenedEvent_forUpdateAction() {
        when(deduplicator.markFirst("502:key-1")).thenReturn(true);

        receiver.receive("Merge Request Hook", "workspace-secret", "key-1", "uuid", MR);

        assertThat(publishedEvents).isEmpty();
    }

    @Test
    @DisplayName("Note Hook은 merge_request.iid를 읽어 gitlab.note를 발행한다")
    void acceptsNoteHookAndPublishes() {
        when(deduplicator.markFirst("502:key-2")).thenReturn(true);

        GitLabWebhookReceipt receipt = receiver.receive("Note Hook", "workspace-secret", "key-2", "uuid", NOTE);

        assertThat(receipt.outcome()).isEqualTo(ACCEPTED);
        ArgumentCaptor<WorkspaceEvent> captor = ArgumentCaptor.forClass(WorkspaceEvent.class);
        verify(eventBus).publish(captor.capture());
        GitLabNoteEvent event = (GitLabNoteEvent) captor.getValue();
        assertThat(event.workspaceId()).isEqualTo(41L);
        assertThat(event.projectId()).isEqualTo(502L);
        assertThat(event.mrIid()).isEqualTo(42L);
        assertThat(event.action()).isEqualTo("create");
    }

    @Test
    @DisplayName("MR이 아닌 코멘트는 ignored_event로 끝낸다")
    void ignoresNonMergeRequestComment() {
        assertThat(receiver.receive("Note Hook", "workspace-secret", "key-3", "uuid", ISSUE_NOTE).outcome())
                .isEqualTo(IGNORED_EVENT);
        verify(eventBus, never()).publish(any());
        verify(deduplicator, never()).markFirst(anyString());
    }

    @Test
    @DisplayName("다른 워크스페이스의 secret은 인증 실패로 끝낸다")
    void rejectsForeignSecret() {
        assertThat(receiver.receive("Merge Request Hook", "other-secret", "key-4", "uuid", MR).outcome())
                .isEqualTo(INVALID_SECRET);
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("secret이 발급되지 않은 연결은 인증 실패로 끝낸다")
    void rejectsWhenSecretNotIssued() {
        connection.clearGitLabWebhook();

        assertThat(receiver.receive("Merge Request Hook", "anything", "key-5", "uuid", MR).outcome())
                .isEqualTo(INVALID_SECRET);
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("미연결 프로젝트는 unknown_project로 끝낸다")
    void rejectsUnknownProject() {
        when(connectionRepository.findByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, "lab.ssafy.com", "999")).thenReturn(Optional.empty());

        assertThat(receiver.receive("Merge Request Hook", "workspace-secret", "key-6", "uuid",
                MR.replace("502", "999")).outcome()).isEqualTo(UNKNOWN_PROJECT);
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("같은 Idempotency-Key 재전송은 duplicate로 처리하고 발행하지 않는다")
    void marksDuplicateDelivery() {
        when(deduplicator.markFirst("502:key-7")).thenReturn(false);

        assertThat(receiver.receive("Merge Request Hook", "workspace-secret", "key-7", "uuid", MR).outcome())
                .isEqualTo(DUPLICATE);
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("같은 Idempotency-Key라도 프로젝트가 다르면 각각 처리한다")
    void scopesIdempotencyKeyByProject() {
        WorkspaceToolConnection secondConnection = connection(999L, 42L);
        secondConnection.configureGitLabWebhook(882L, "https://hooks.example.test/api/gitlab/webhooks", "enc-secret-2");
        when(connectionRepository.findByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, "lab.ssafy.com", "999")).thenReturn(Optional.of(secondConnection));
        when(cipher.decrypt("enc-secret-2")).thenReturn("workspace-secret");
        when(deduplicator.markFirst("502:shared-key")).thenReturn(true);
        when(deduplicator.markFirst("999:shared-key")).thenReturn(true);

        assertThat(receiver.receive("Merge Request Hook", "workspace-secret", "shared-key", "uuid", MR).outcome())
                .isEqualTo(ACCEPTED);
        assertThat(receiver.receive("Merge Request Hook", "workspace-secret", "shared-key", "uuid",
                MR.replace("502", "999")).outcome()).isEqualTo(ACCEPTED);

        verify(eventBus, times(2)).publish(any(WorkspaceEvent.class));
    }

    @Test
    @DisplayName("Idempotency-Key가 없으면 payload hash로 중복을 제거한다")
    void fallsBackToPayloadHash() {
        when(deduplicator.markFirst(anyString())).thenReturn(true);

        receiver.receive("Merge Request Hook", "workspace-secret", null, "uuid", MR);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(deduplicator).markFirst(captor.capture());
        assertThat(captor.getValue()).startsWith("502:").hasSizeGreaterThan(60);
    }

    @Test
    @DisplayName("iid가 없으면 중복 제거 키를 소모하지 않고 invalid_payload로 끝낸다")
    void iidValidationRunsBeforeDeduplication() {
        String noIid = """
                {"project":{"id":502},"object_attributes":{"action":"update"}}
                """;

        assertThat(receiver.receive("Merge Request Hook", "workspace-secret", "key-8", "uuid", noIid).outcome())
                .isEqualTo(INVALID_PAYLOAD);
        verify(deduplicator, never()).markFirst(anyString());
    }

    @Test
    @DisplayName("Note Hook의 MR 번호가 없으면 invalid_payload로 끝낸다")
    void noteWithoutMergeRequestIidIsInvalid() {
        String noIid = """
                {"project":{"id":502},
                 "object_attributes":{"action":"create","noteable_type":"MergeRequest"}}
                """;

        assertThat(receiver.receive("Note Hook", "workspace-secret", "key-9", "uuid", noIid).outcome())
                .isEqualTo(INVALID_PAYLOAD);
        verify(eventBus, never()).publish(any());
        verify(deduplicator, never()).markFirst(anyString());
    }

    @Test
    @DisplayName("잘못된 JSON은 invalid_payload로 처리한다")
    void rejectsMalformedPayload() {
        assertThat(receiver.receive("Merge Request Hook", "workspace-secret", "key-10", "uuid", "not-json").outcome())
                .isEqualTo(INVALID_PAYLOAD);
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("Push Hook은 ignored_event로 끝내고 발행하지 않는다")
    void ignoresPushHook() {
        assertThat(receiver.receive("Push Hook", "workspace-secret", "key-11", "uuid", "{}").outcome())
                .isEqualTo(IGNORED_EVENT);
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("SSE 발행이 실패해도 웹훅 수신은 accepted를 유지한다")
    void publishFailureDoesNotFailWebhook() {
        when(deduplicator.markFirst("502:key-12")).thenReturn(true);
        doThrow(new RuntimeException("emitter down")).when(eventBus).publish(any());

        assertThat(receiver.receive("Merge Request Hook", "workspace-secret", "key-12", "uuid", MR).outcome())
                .isEqualTo(ACCEPTED);
    }

    @Test
    @DisplayName("허용 목록에 없는 action도 원문 그대로 전달한다")
    void passesThroughUnknownAction() {
        when(deduplicator.markFirst("502:key-13")).thenReturn(true);

        receiver.receive("Merge Request Hook", "workspace-secret", "key-13", "uuid",
                MR.replace("update", "unapproval"));

        ArgumentCaptor<WorkspaceEvent> captor = ArgumentCaptor.forClass(WorkspaceEvent.class);
        verify(eventBus).publish(captor.capture());
        assertThat(((GitLabMergeRequestEvent) captor.getValue()).action()).isEqualTo("unapproval");
    }

    @Test
    void logsRawPayloadForWebhookInspection() {
        when(deduplicator.markFirst("502:delivery-raw")).thenReturn(true);
        Logger logger = (Logger) LoggerFactory.getLogger(GitLabWebhookReceiver.class);
        Level previousLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            receiver.receive("Merge Request Hook", "workspace-secret", "delivery-raw", "uuid", MR);

            assertThat(appender.list).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.DEBUG);
                assertThat(event.getFormattedMessage()).contains(MR);
            });
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(previousLevel);
        }
    }

    private WorkspaceToolConnection connection(long projectId, long workspaceId) {
        Workspace workspace = Workspace.create("webhook-team");
        ReflectionTestUtils.setField(workspace, "id", workspaceId);
        return WorkspaceToolConnection.gitLab(workspace, "lab.ssafy.com", projectId,
                "44", "team", "project", 1L, "encrypted-pat", Instant.now().plusSeconds(3600));
    }
}
