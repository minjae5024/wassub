package com.sixmen.backend.integration.gitlab.webhook;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.ai.review.service.AiReviewDispatcher;
import com.sixmen.backend.ai.review.service.AiReviewNoteService;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookPayload;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt.Outcome;
import com.sixmen.backend.integration.gitlab.webhook.event.GitLabMergeRequestOpenedEvent;
import com.sixmen.backend.integration.jira.service.JiraMergedIssueTransitionService;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.notification.event.GitLabMergeRequestEvent;
import com.sixmen.backend.notification.event.GitLabNoteEvent;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class GitLabWebhookReceiver {
    private static final String INSTANCE_ID = "lab.ssafy.com";
    private static final String MR_HOOK = "Merge Request Hook";
    private static final String NOTE_HOOK = "Note Hook";
    private static final String MERGE_ACTION = "merge";

    private final ObjectMapper objectMapper;
    private final WorkspaceToolConnectionRepository connectionRepository;
    private final GitLabWebhookDeduplicator deduplicator;
    private final OAuthTokenCipher cipher;
    private final DashboardEventBus eventBus;
    private final AiReviewDispatcher aiReviewDispatcher;
    private final ApplicationEventPublisher eventPublisher;
    private final JiraMergedIssueTransitionService jiraTransitionService;

    public GitLabWebhookReceipt receive(String event, String providedSecret, String idempotencyKey,
                                        String webhookId, String rawPayload) {
        log.info("GitLab webhook request received: event={}, webhookId={}", event, webhookId);
        log.debug("GitLab webhook raw payload: event={}, webhookId={}, payload={}", event, webhookId, rawPayload);
        if (!MR_HOOK.equals(event) && !NOTE_HOOK.equals(event)) {
            return logged(receipt(Outcome.IGNORED_EVENT, event, webhookId, null, null, null, null));
        }

        GitLabWebhookPayload payload;
        try {
            payload = objectMapper.readValue(rawPayload, GitLabWebhookPayload.class);
        } catch (Exception exception) {
            return logged(receipt(Outcome.INVALID_PAYLOAD, event, webhookId, null, null, null, null));
        }

        // Why: 이 단계의 projectId는 어느 워크스페이스 secret으로 검증할지 고르는 라우팅 키일 뿐이다.
        // 아직 신뢰하지 않는다.
        Long projectId = payload.resolvedProjectId();
        if (projectId == null) {
            return logged(receipt(Outcome.INVALID_PAYLOAD, event, webhookId, null, null, null, null));
        }
        WorkspaceToolConnection connection = connectionRepository
                .findByProviderAndInstanceIdAndExternalProjectId(ToolProvider.GITLAB, INSTANCE_ID, projectId.toString())
                .orElse(null);
        if (connection == null) {
            return logged(receipt(Outcome.UNKNOWN_PROJECT, event, webhookId, projectId, null, null, null));
        }
        if (!secretMatches(connection, providedSecret)) {
            return logged(receipt(Outcome.INVALID_SECRET, event, webhookId, projectId,
                    connection.getWorkspaceId(), null, null));
        }
        if (NOTE_HOOK.equals(event) && !isMergeRequestComment(payload)) {
            return logged(receipt(Outcome.IGNORED_EVENT, event, webhookId, projectId,
                    connection.getWorkspaceId(), null, null));
        }
        if (NOTE_HOOK.equals(event) && isAiAuthoredNote(payload)) {
            return logged(receipt(Outcome.IGNORED_EVENT, event, webhookId, projectId,
                    connection.getWorkspaceId(), null, null));
        }

        Long mrIid = payload.resolvedMrIid(event);
        String action = payload.objectAttributes() == null ? null : payload.objectAttributes().action();
        if (mrIid == null) {
            return logged(receipt(Outcome.INVALID_PAYLOAD, event, webhookId, projectId,
                    connection.getWorkspaceId(), null, action));
        }

        // Why: iid 검증을 여기보다 뒤로 미루면 잘못된 payload가 중복 제거 키를 소모해서, 같은 배달을
        // 다시 받았을 때 응답이 400에서 204로 바뀐다.
        boolean first = deduplicator.markFirst(deliveryKey(projectId, idempotencyKey, event, rawPayload));
        Long workspaceId = connection.getWorkspaceId();
        if (!first) {
            return logged(receipt(Outcome.DUPLICATE, event, webhookId, projectId, workspaceId, mrIid, action));
        }
        publish(event, workspaceId, projectId, mrIid, action);
        // Why: open만 게시한다. update/merge/close까지 보내면 MR 하나가 채널을 여러 번 울린다.
        // "MR을 연 사람 = 작성자"가 성립하는 것도 open뿐이라 게시자 실명(top-level user.name)을
        // 신뢰할 수 있다(flows/gitlab-mr-mattermost-notification.md §2).
        if (MR_HOOK.equals(event) && "open".equals(action)) {
            eventPublisher.publishEvent(new GitLabMergeRequestOpenedEvent(workspaceId, payload));
        }
        if (MR_HOOK.equals(event)) {
            dispatchAiReviewIfCodeChanged(workspaceId, projectId, mrIid, payload.objectAttributes());
            transitionJiraIssueIfMerged(workspaceId, mrIid, action, payload.objectAttributes());
        }
        return logged(receipt(Outcome.ACCEPTED, event, webhookId, projectId, workspaceId, mrIid, action));
    }

    /**
     * 코드가 실제로 바뀐 MR 이벤트에만 AI 리뷰를 건다.
     *
     * <p>GitLab은 제목·label·reviewer 변경도 {@code action=update}로 보낸다. 걸러내지 않으면
     * 오타 하나 고칠 때마다 LLM이 돈다. <b>코드 변경에만 {@code oldrev}가 실린다</b>(실측 확인).
     */
    private void dispatchAiReviewIfCodeChanged(Long workspaceId, Long projectId, Long mrIid,
                                               GitLabWebhookPayload.ObjectAttributes attrs) {
        // Why: 아래 게이트는 모두 조용히 return했다. 204만 보고는 "AI 리뷰가 걸렸는지" 알 수 없어
        // 걸러낸 이유를 반드시 남긴다 — 실제로 state=merged 때문에 무시된 것을 통신 장애로 오진했다.
        if (attrs == null || !isCodeChanged(attrs)) {
            log.info("AI 리뷰 건너뜀: reason=코드 변경 없음, workspaceId={}, mrIid={}, action={}, oldrev={}",
                    workspaceId, mrIid, attrs == null ? null : attrs.action(),
                    attrs == null ? null : attrs.oldrev());
            return;
        }
        if (Boolean.TRUE.equals(attrs.draft()) || !"opened".equals(attrs.state())) {
            log.info("AI 리뷰 건너뜀: reason=draft 또는 opened 아님, workspaceId={}, mrIid={}, draft={}, state={}",
                    workspaceId, mrIid, attrs.draft(), attrs.state());
            return;
        }
        if (attrs.lastCommit() == null || attrs.lastCommit().id() == null) {
            log.warn("AI 리뷰 대상이지만 last_commit이 없습니다: workspaceId={}, mrIid={}", workspaceId, mrIid);
            return;
        }
        log.info("AI 리뷰 위탁 시작: workspaceId={}, projectId={}, mrIid={}, action={}, headSha={}",
                workspaceId, projectId, mrIid, attrs.action(), attrs.lastCommit().id());
        // Why: SSE와 같은 이유로 여기서 예외를 올리지 않는다. 5xx를 주면 GitLab이 연속 실패로
        // 훅을 자동 비활성화해 대시보드 알림까지 함께 끊긴다.
        //
        // 단, dispatchMrReview는 @Async라 **리뷰 위탁 중 발생한 예외는 여기로 오지 않는다** —
        // 별도 스레드에서 터지고 AiReviewAsyncExceptionHandler가 받는다. 이 catch가 잡는 것은
        // 호출 자체가 동기적으로 실패하는 경우(스레드 풀 거부 등)뿐이다.
        try {
            aiReviewDispatcher.dispatchMrReview(workspaceId, projectId, mrIid, attrs.lastCommit().id());
        } catch (RuntimeException exception) {
            log.error("AI 리뷰 작업 전달을 시작하지 못했습니다: workspaceId={}, mrIid={}", workspaceId, mrIid, exception);
        }
    }

    /**
     * 머지된 MR에 연결된 Jira 이슈를 완료로 옮긴다.
     *
     * <p>{@code action=merge}만 본다. {@code approved}는 승인 도장일 뿐 아직 병합이 아니다.
     */
    private void transitionJiraIssueIfMerged(Long workspaceId, Long mrIid, String action,
                                             GitLabWebhookPayload.ObjectAttributes attrs) {
        if (attrs == null || !MERGE_ACTION.equals(action)) {
            return;
        }
        // Why: AI 리뷰 위탁과 같은 이유로 예외를 올리지 않는다. 5xx를 주면 GitLab이 연속 실패로 훅을
        // 자동 비활성화해 대시보드 알림까지 함께 끊긴다. transitionToDone은 @Async라 이 catch가 잡는
        // 것은 호출 자체가 동기적으로 실패하는 경우(스레드 풀 거부 등)뿐이다.
        try {
            jiraTransitionService.transitionToDone(workspaceId, mrIid, attrs.title(), attrs.sourceBranch());
        } catch (RuntimeException exception) {
            log.error("Jira 자동 전이를 시작하지 못했습니다: workspaceId={}, mrIid={}", workspaceId, mrIid, exception);
        }
    }

    private boolean isCodeChanged(GitLabWebhookPayload.ObjectAttributes attrs) {
        String action = attrs.action();
        return "open".equals(action)
                || "reopen".equals(action)
                || ("update".equals(action) && attrs.oldrev() != null);
    }

    // Why: SSE는 갱신 힌트일 뿐이다. 발행이 실패해도 웹훅에 5xx를 돌려주지 않는다 — GitLab이 연속
    // 실패로 훅을 자동 비활성화한다. 사용자는 다음 REST 조회에서 최신 상태를 얻는다.
    private void publish(String event, Long workspaceId, Long projectId, Long mrIid, String action) {
        try {
            Instant now = Instant.now();
            eventBus.publish(MR_HOOK.equals(event)
                    ? new GitLabMergeRequestEvent(workspaceId, projectId, mrIid, action, now)
                    : new GitLabNoteEvent(workspaceId, projectId, mrIid, action, now));
        } catch (RuntimeException exception) {
            log.warn("SSE publish failed for GitLab webhook: workspaceId={}, mrIid={}", workspaceId, mrIid, exception);
        }
    }

    private boolean isMergeRequestComment(GitLabWebhookPayload payload) {
        return payload.objectAttributes() != null
                && "MergeRequest".equals(payload.objectAttributes().noteableType());
    }

    // Why: AI가 쓴 note는 callback 경로에서 이미 ai.review.completed로 알렸다. Note Hook에서 또
    // 발행하면 대시보드가 사람 코멘트로 오해한다. marker는 AiReviewNoteService가 본문 끝에 넣는다.
    private boolean isAiAuthoredNote(GitLabWebhookPayload payload) {
        return payload.objectAttributes() != null
                && payload.objectAttributes().note() != null
                && payload.objectAttributes().note().contains(AiReviewNoteService.MARKER_PREFIX);
    }

    // Why: 전역 secret 하나면 그 값을 아는 사람이 아무 projectId나 넣어 위조할 수 있다. SSE를 붙이는
    // 순간 임의의 워크스페이스 대시보드에 가짜 이벤트를 밀어넣는 경로가 되므로 연결별 secret으로 검증한다.
    private boolean secretMatches(WorkspaceToolConnection connection, String provided) {
        String encrypted = connection.getEncryptedGitlabWebhookSecret();
        if (provided == null || encrypted == null) {
            log.warn("GitLab webhook secret 검증 불가: workspaceId={}, headerPresent={}, storedSecretPresent={}",
                    connection.getWorkspaceId(), provided != null, encrypted != null);
            return false;
        }
        String expected;
        try {
            expected = cipher.decrypt(encrypted);
        } catch (RuntimeException exception) {
            log.warn("GitLab webhook secret decryption failed: workspaceId={}", connection.getWorkspaceId(), exception);
            return false;
        }
        // Why: secret 값 자체는 절대 남기지 않는다. 길이만으로도 "헤더를 아예 안 보냈다"와
        // "값이 틀렸다"를 구분할 수 있어 디버깅에는 충분하다.
        boolean matched = expected != null && MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
        if (!matched) {
            log.warn("GitLab webhook secret 불일치: workspaceId={}, providedLength={}, expectedLength={}",
                    connection.getWorkspaceId(), provided.length(), expected == null ? 0 : expected.length());
        }
        return matched;
    }

    private String deliveryKey(Long projectId, String idempotencyKey, String event, String rawPayload) {
        String key = idempotencyKey == null || idempotencyKey.isBlank()
                ? hash(event + ":" + rawPayload)
                : idempotencyKey;
        return projectId + ":" + key;
    }

    private String hash(String source) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private GitLabWebhookReceipt receipt(Outcome outcome, String event, String webhookId, Long projectId,
                                         Long workspaceId, Long mrIid, String action) {
        return new GitLabWebhookReceipt(outcome, event, webhookId, projectId, workspaceId, mrIid, action);
    }

    private GitLabWebhookReceipt logged(GitLabWebhookReceipt receipt) {
        String message = "GitLab webhook received: outcome={}, event={}, webhookId={}, projectId={}, "
                + "workspaceId={}, mrIid={}, action={}";
        if (receipt.outcome() == Outcome.ACCEPTED || receipt.outcome() == Outcome.DUPLICATE
                || receipt.outcome() == Outcome.IGNORED_EVENT) {
            log.info(message, receipt.outcome().name().toLowerCase(), receipt.event(), receipt.webhookId(),
                    receipt.projectId(), receipt.workspaceId(), receipt.mrIid(), receipt.action());
        } else {
            log.warn(message, receipt.outcome().name().toLowerCase(), receipt.event(), receipt.webhookId(),
                    receipt.projectId(), receipt.workspaceId(), receipt.mrIid(), receipt.action());
        }
        return receipt;
    }
}
