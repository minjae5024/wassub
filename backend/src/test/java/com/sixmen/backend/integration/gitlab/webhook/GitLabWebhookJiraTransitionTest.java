package com.sixmen.backend.integration.gitlab.webhook;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.ai.review.service.AiReviewDispatcher;
import com.sixmen.backend.integration.jira.service.JiraMergedIssueTransitionService;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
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

/** MR 머지 감지 → Jira 자동 전이 위탁. 전이 자체의 해석은 {@code JiraMergedIssueTransitionServiceTest}. */
@ExtendWith(MockitoExtension.class)
class GitLabWebhookJiraTransitionTest {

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
        Workspace workspace = Workspace.create("jira-transition-team");
        ReflectionTestUtils.setField(workspace, "id", 5L);
        WorkspaceToolConnection connection = WorkspaceToolConnection.gitLab(workspace, "lab.ssafy.com",
                1373907L, "44", "team", "project", 1L, "encrypted-pat", Instant.now().plusSeconds(3600));
        connection.configureGitLabWebhook(881L, "https://hooks.example.test/api/gitlab/webhooks", "enc");

        lenient().when(connectionRepository.findByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, "lab.ssafy.com", "1373907")).thenReturn(Optional.of(connection));
        lenient().when(cipher.decrypt("enc")).thenReturn(SECRET);
        lenient().when(deduplicator.markFirst(anyString())).thenReturn(true);
    }

    private String mrPayload(String action, String state, String title, String sourceBranch) {
        return """
                {"project":{"id":1373907},
                 "object_attributes":{"iid":112,"action":"%s","draft":false,"state":"%s",
                 "title":"%s","source_branch":"%s","last_commit":{"id":"e66e4e0e"}}}
                """.formatted(action, state, title, sourceBranch);
    }

    private void receive(String payload) {
        receiver.receive("Merge Request Hook", SECRET, "delivery-1", "hook-1", payload);
    }

    @Test
    @DisplayName("MR Hook_머지됨_Jira 전이를 위탁한다")
    void receive_mergeAction_delegatesTransition() {
        receive(mrPayload("merge", "merged", "[S15P11A502-204] 자동 전이",
                "feature/S15P11A502-204-auto-transition"));

        verify(jiraTransitionService).transitionToDone(5L, 112L, "[S15P11A502-204] 자동 전이",
                "feature/S15P11A502-204-auto-transition");
    }

    @Test
    @DisplayName("MR Hook_승인만 됨_Jira 전이를 위탁하지 않는다")
    void receive_approvedAction_doesNotTransition() {
        // Why: approved는 승인 도장일 뿐 아직 병합이 아니다. 여기서 옮기면 머지되지 않은 이슈가 완료된다.
        receive(mrPayload("approved", "opened", "[S15P11A502-204] 자동 전이",
                "feature/S15P11A502-204-auto-transition"));

        verify(jiraTransitionService, never()).transitionToDone(anyLong(), anyLong(), any(), any());
    }

    @Test
    @DisplayName("MR Hook_머지 없이 닫힘_Jira 전이를 위탁하지 않는다")
    void receive_closeAction_doesNotTransition() {
        receive(mrPayload("close", "closed", "[S15P11A502-204] 자동 전이",
                "feature/S15P11A502-204-auto-transition"));

        verify(jiraTransitionService, never()).transitionToDone(anyLong(), anyLong(), any(), any());
    }

    @Test
    @DisplayName("MR Hook_중복 배달_Jira 전이를 두 번 위탁하지 않는다")
    void receive_duplicateDelivery_doesNotTransitionTwice() {
        when(deduplicator.markFirst(anyString())).thenReturn(false);

        receive(mrPayload("merge", "merged", "[S15P11A502-204] 자동 전이",
                "feature/S15P11A502-204-auto-transition"));

        verify(jiraTransitionService, never()).transitionToDone(anyLong(), anyLong(), any(), any());
    }

    @Test
    @DisplayName("MR Hook_전이 위탁이 예외_웹훅 처리를 막지 않는다")
    void receive_transitionThrows_doesNotBreakWebhook() {
        // Why: 여기서 예외가 올라가면 컨트롤러가 5xx를 주고, GitLab이 연속 실패로 훅을 자동 비활성화한다.
        doThrow(new RuntimeException("Jira down"))
                .when(jiraTransitionService).transitionToDone(anyLong(), anyLong(), any(), any());

        receive(mrPayload("merge", "merged", "[S15P11A502-204] 자동 전이",
                "feature/S15P11A502-204-auto-transition"));
        // 예외가 밖으로 나오지 않으면 성공이다.
    }

    @Test
    @DisplayName("MR Hook_머지됨_AI 리뷰는 걸지 않는다")
    void receive_mergeAction_doesNotDispatchAiReview() {
        // Why: 이미 머지된 MR에 리뷰를 달아봐야 소용없다. 기존 게이트(state=opened)가 막는지 확인한다.
        receive(mrPayload("merge", "merged", "[S15P11A502-204] 자동 전이",
                "feature/S15P11A502-204-auto-transition"));

        verify(aiReviewDispatcher, never()).dispatchMrReview(anyLong(), anyLong(), anyLong(), anyString());
    }
}
