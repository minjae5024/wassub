package com.sixmen.backend.integration.gitlab.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.ai.review.service.AiReviewDispatcher;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt;
import com.sixmen.backend.integration.jira.service.JiraMergedIssueTransitionService;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.notification.event.GitLabNoteEvent;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class GitLabWebhookAiNoteFilterTest {

    private static final String SECRET = "hook-secret";

    @Mock private WorkspaceToolConnectionRepository connectionRepository;
    @Mock private GitLabWebhookDeduplicator deduplicator;
    @Mock private OAuthTokenCipher cipher;
    @Mock private DashboardEventBus eventBus;
    @Mock private AiReviewDispatcher aiReviewDispatcher;
    @Mock private JiraMergedIssueTransitionService jiraTransitionService;

    private GitLabWebhookReceiver receiver;

    @BeforeEach
    void setUp() {
        receiver = new GitLabWebhookReceiver(new ObjectMapper(), connectionRepository, deduplicator,
                cipher, eventBus, aiReviewDispatcher, event -> {}, jiraTransitionService);

        // WorkspaceToolConnection의 기본 생성자는 PROTECTED다. 기존 테스트와 같이 팩토리를 쓴다.
        Workspace workspace = Workspace.create("ai-review-team");
        ReflectionTestUtils.setField(workspace, "id", 5L);
        WorkspaceToolConnection connection = WorkspaceToolConnection.gitLab(workspace, "lab.ssafy.com",
                1373907L, "44", "team", "project", 1L, "encrypted-pat", Instant.now().plusSeconds(3600));
        connection.configureGitLabWebhook(881L, "https://hooks.example.test/api/gitlab/webhooks", "enc");

        lenient().when(connectionRepository.findByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, "lab.ssafy.com", "1373907")).thenReturn(Optional.of(connection));
        lenient().when(cipher.decrypt("enc")).thenReturn(SECRET);
        lenient().when(deduplicator.markFirst(anyString())).thenReturn(true);
    }

    private GitLabWebhookReceipt receiveNote(String note) {
        String payload = """
                {"project":{"id":1373907},
                 "object_attributes":{"id":2686001,"action":"create","noteable_type":"MergeRequest",
                 "note":"%s"},
                 "merge_request":{"iid":112}}
                """.formatted(note);
        return receiver.receive("Note Hook", SECRET, "delivery-1", "hook-1", payload);
    }

    @Test
    @DisplayName("Note Hook_AI가 쓴 note_SSE를 발행하지 않는다")
    void receive_aiAuthoredNote_doesNotPublishSse() {
        // Why: AI note는 callback 경로에서 이미 ai.review.completed를 발행했다. 여기서 또 알리면
        // 대시보드가 '사람이 코멘트를 달았다'로 오해한다.
        GitLabWebhookReceipt receipt = receiveNote("## AI 리뷰 <!-- ssagy-ai-review:job-1 -->");

        assertThat(receipt.outcome()).isEqualTo(GitLabWebhookReceipt.Outcome.IGNORED_EVENT);
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("Note Hook_사람이 쓴 note_gitlab.note SSE를 발행한다")
    void receive_humanNote_publishesNoteEvent() {
        GitLabWebhookReceipt receipt = receiveNote("이 부분 다시 봐주세요");

        assertThat(receipt.outcome()).isEqualTo(GitLabWebhookReceipt.Outcome.ACCEPTED);
        verify(eventBus).publish(any(GitLabNoteEvent.class));
    }

    @Test
    @DisplayName("Note Hook_AI note_AI 리뷰를 다시 트리거하지 않는다")
    void receive_aiAuthoredNote_doesNotTriggerReview() {
        receiveNote("## AI 리뷰 <!-- ssagy-ai-review:job-1 -->");

        verify(aiReviewDispatcher, never()).dispatchMrReview(anyLong(), anyLong(), anyLong(), anyString());
    }
}
