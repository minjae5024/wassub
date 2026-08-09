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

@ExtendWith(MockitoExtension.class)
class GitLabWebhookAiReviewTest {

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

    private String mrPayload(String action, String oldrev, boolean draft, String state) {
        String oldrevField = oldrev == null ? "" : "\"oldrev\":\"" + oldrev + "\",";
        return """
                {"project":{"id":1373907},
                 "object_attributes":{"iid":112,"action":"%s",%s"draft":%s,"state":"%s",
                 "last_commit":{"id":"e66e4e0e"}}}
                """.formatted(action, oldrevField, draft, state);
    }

    private void receive(String payload) {
        receiver.receive("Merge Request Hook", SECRET, "delivery-1", "hook-1", payload);
    }

    @Test
    @DisplayName("MR Hook_새 commit이 있는 update_AI 리뷰 작업을 생성한다")
    void receive_updateWithOldrev_dispatchesAiReview() {
        receive(mrPayload("update", "261c40d9", false, "opened"));

        verify(aiReviewDispatcher).dispatchMrReview(5L, 1373907L, 112L, "e66e4e0e");
    }

    @Test
    @DisplayName("MR Hook_MR 최초 생성_AI 리뷰 작업을 생성한다")
    void receive_openAction_dispatchesAiReview() {
        receive(mrPayload("open", null, false, "opened"));

        verify(aiReviewDispatcher).dispatchMrReview(5L, 1373907L, 112L, "e66e4e0e");
    }

    @Test
    @DisplayName("MR Hook_제목만 바뀐 update_AI 리뷰를 생성하지 않는다")
    void receive_updateWithoutOldrev_doesNotDispatch() {
        // Why: 제목·label·reviewer 변경도 action=update로 온다. oldrev가 없는 것이 유일한 구분자다.
        receive(mrPayload("update", null, false, "opened"));

        verify(aiReviewDispatcher, never()).dispatchMrReview(anyLong(), anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("MR Hook_Draft MR_AI 리뷰를 생성하지 않는다")
    void receive_draftMergeRequest_doesNotDispatch() {
        receive(mrPayload("update", "261c40d9", true, "opened"));

        verify(aiReviewDispatcher, never()).dispatchMrReview(anyLong(), anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("MR Hook_close된 MR_AI 리뷰를 생성하지 않는다")
    void receive_closedMergeRequest_doesNotDispatch() {
        receive(mrPayload("close", null, false, "closed"));

        verify(aiReviewDispatcher, never()).dispatchMrReview(anyLong(), anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("MR Hook_approve 이벤트_AI 리뷰를 생성하지 않는다")
    void receive_approvedAction_doesNotDispatch() {
        receive(mrPayload("approved", null, false, "opened"));

        verify(aiReviewDispatcher, never()).dispatchMrReview(anyLong(), anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("MR Hook_중복 배달_AI 리뷰를 두 번 생성하지 않는다")
    void receive_duplicateDelivery_doesNotDispatchTwice() {
        when(deduplicator.markFirst(anyString())).thenReturn(false);

        receive(mrPayload("update", "261c40d9", false, "opened"));

        verify(aiReviewDispatcher, never()).dispatchMrReview(anyLong(), anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("MR Hook_AI 리뷰 생성이 예외_웹훅 처리를 막지 않는다")
    void receive_dispatchThrows_doesNotBreakWebhook() {
        // Why: 여기서 예외가 올라가면 컨트롤러가 5xx를 주고, GitLab이 연속 실패로 훅을 자동 비활성화한다.
        // dispatchMrReview는 @Async라 반환형이 void다 — doThrow 형식으로 스텁한다.
        doThrow(new RuntimeException("FastAPI down"))
                .when(aiReviewDispatcher).dispatchMrReview(anyLong(), anyLong(), anyLong(), anyString());

        receive(mrPayload("update", "261c40d9", false, "opened"));
        // 예외가 밖으로 나오지 않으면 성공이다.
    }
}
