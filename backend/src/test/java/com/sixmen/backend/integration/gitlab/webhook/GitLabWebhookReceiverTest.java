package com.sixmen.backend.integration.gitlab.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt;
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
    private static final String PUSH = """
            {"project":{"id":502},"ref":"refs/heads/develop","before":"a","after":"b","commits":[{"id":"c"}]}
            """;

    @Mock private WorkspaceToolConnectionRepository connectionRepository;
    @Mock private GitLabWebhookDeduplicator deduplicator;
    private GitLabWebhookReceiver receiver;

    @BeforeEach
    void setUp() {
        receiver = new GitLabWebhookReceiver(new ObjectMapper(), connectionRepository, deduplicator, "local-test-secret");
        Workspace workspace = Workspace.create("webhook-team");
        ReflectionTestUtils.setField(workspace, "id", 41L);
        WorkspaceToolConnection connection = WorkspaceToolConnection.gitLab(workspace, "lab.ssafy.com", 502L,
                "44", "team", "project", 1L, "encrypted-pat", Instant.now().plusSeconds(3600));
        lenient().when(connectionRepository.findByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, "lab.ssafy.com", "502")).thenReturn(Optional.of(connection));
    }

    @Test
    @DisplayName("유효한 Push Hook은 프로젝트와 secret을 검증해 accepted로 수신한다")
    void acceptsPushForKnownProjectAndSecret() {
        when(deduplicator.markFirst("delivery-1")).thenReturn(true);

        GitLabWebhookReceipt receipt = receiver.receive("Push Hook", "local-test-secret", "delivery-1", PUSH);

        assertThat(receipt.outcome()).isEqualTo(GitLabWebhookReceipt.Outcome.ACCEPTED);
        assertThat(receipt.workspaceId()).isEqualTo(41L);
        assertThat(receipt.ref()).isEqualTo("refs/heads/develop");
    }

    @Test
    @DisplayName("지원하지 않는 이벤트는 연결과 secret 검증 없이 ignored_event로 처리한다")
    void ignoresUnsupportedEvent() {
        assertThat(receiver.receive("Pipeline Hook", "local-test-secret", null, PUSH).outcome())
                .isEqualTo(GitLabWebhookReceipt.Outcome.IGNORED_EVENT);
    }

    @Test
    @DisplayName("잘못된 JSON은 invalid_payload로 처리한다")
    void rejectsMalformedPayload() {
        assertThat(receiver.receive("Push Hook", "local-test-secret", null, "not-json").outcome())
                .isEqualTo(GitLabWebhookReceipt.Outcome.INVALID_PAYLOAD);
    }

    @Test
    @DisplayName("같은 delivery는 duplicate로 처리한다")
    void marksDuplicateDelivery() {
        when(deduplicator.markFirst("delivery-1")).thenReturn(false);
        assertThat(receiver.receive("Push Hook", "local-test-secret", "delivery-1", PUSH).outcome())
                .isEqualTo(GitLabWebhookReceipt.Outcome.DUPLICATE);
    }

    @Test
    void logsRawPayloadForWebhookInspection() {
        when(deduplicator.markFirst("delivery-raw")).thenReturn(true);
        Logger logger = (Logger) LoggerFactory.getLogger(GitLabWebhookReceiver.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            receiver.receive("Push Hook", "local-test-secret", "delivery-raw", PUSH);

            assertThat(appender.list).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.INFO);
                assertThat(event.getFormattedMessage()).contains(PUSH);
            });
        } finally {
            logger.detachAppender(appender);
        }
    }
}
