package com.sixmen.backend.ai.review.controller;

import com.sixmen.backend.ai.review.client.dto.AiReviewCallbackRequest;
import com.sixmen.backend.ai.review.client.dto.GitLabCredentialResponse;
import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.domain.AiReviewJobStatus;
import com.sixmen.backend.ai.review.repository.AiReviewJobRepository;
import com.sixmen.backend.ai.review.service.AiReviewCallbackService;
import com.sixmen.backend.ai.review.service.AiReviewNoteService;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContext;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContextService;
import com.sixmen.backend.notification.event.AiReviewCompleted;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import jakarta.validation.Valid;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * FastAPI worker가 {@code X-Internal-Api-Key}로 호출하는 내부 엔드포인트.
 *
 * <p>프론트용 조회 API({@code /api/**}, JWT)와 <b>클래스를 분리</b>한다 — 인가는 클래스가 아니라
 * URL 경로로 판단되므로, 한 클래스에 섞으면 어느 메서드가 어느 인증을 받는지 알 수 없다.
 */
@Slf4j
@RestController
@RequestMapping("/internal/ai-review")
@RequiredArgsConstructor
public class AiReviewInternalController {

    private final AiReviewJobRepository repository;
    private final WorkspaceGitLabContextService gitLabContextService;
    private final AiReviewCallbackService callbackService;
    private final AiReviewNoteService noteService;
    private final DashboardEventBus eventBus;

    /**
     * ② GitLab PAT 제공. worker가 작업을 점유한 직후에만 호출한다.
     *
     * <p>발급이 아니라 <b>복호화해서 전달</b>이다 — PAT는 이미 암호화 저장돼 있고 복호화 키는
     * Spring에만 있다. 상태가 맞지 않으면 <b>403</b>을 준다(FastAPI가 재시도 없이 즉시 실패해야 한다).
     */
    @PostMapping("/jobs/{jobId}/gitlab-credential")
    public GitLabCredentialResponse credential(@PathVariable String jobId) {
        AiReviewJob job = repository.findByJobId(jobId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "AI 리뷰 작업을 찾을 수 없습니다."));
        if (job.getStatus() != AiReviewJobStatus.SUBMITTED) {
            log.warn("PAT 발급 거부: jobId={}, status={}", jobId, job.getStatus());
            throw new BusinessException(HttpStatus.FORBIDDEN, "PAT를 발급할 수 없는 작업 상태입니다.");
        }
        WorkspaceGitLabContext context = gitLabContextService.resolveForInternalJob(job.getWorkspaceId());
        return new GitLabCredentialResponse(context.accessToken());
    }

    /**
     * ③ 리뷰 결과 수신 → note 작성 → SSE. <b>전부 동기</b>다.
     *
     * <p>note 작성을 {@code @Async}로 빼지 않는 이유: 이미 2xx를 보낸 뒤라 실패를 알릴 방법이 없고,
     * 아무도 재시도하지 않아 LLM 비용을 태운 리뷰가 영영 MR에 안 달린다. 동기로 두면 예외가 5xx가
     * 되어 <b>FastAPI의 기존 재시도(5회 backoff)가 그대로 동작</b>한다.
     */
    @PostMapping("/callbacks")
    public ResponseEntity<Void> callback(@Valid @RequestBody AiReviewCallbackRequest request) {
        if (callbackService.isSettled(request.jobId())) {
            log.info("중복 callback을 무시합니다: jobId={}", request.jobId());
            return ResponseEntity.ok().build();
        }

        AiReviewJob job = callbackService.saveResult(request);
        log.info("AI 리뷰 callback 수신: jobId={}, status={}, skipReason={}, errorCode={}",
                request.jobId(), job.getStatus(), request.skipReason(), request.errorCode());

        // Why: 리뷰 본문이 있는 경우에만 note를 쓰고 알린다. FAILED·SKIPPED는 조회할 리뷰가
        // 없으므로 ai.review.completed를 발행하면 프런트가 빈 결과를 조회하러 간다.
        if (job.getStatus() != AiReviewJobStatus.RESULT_RECEIVED) {
            return ResponseEntity.ok().build();
        }

        Long noteId = noteService.publish(job);
        callbackService.markCompleted(job.getJobId(), noteId);
        log.info("AI 리뷰 완료(COMPLETED): jobId={}, mrIid={}, gitlabNoteId={}",
                job.getJobId(), job.mrIid(), noteId);
        publishCompleted(job);
        return ResponseEntity.ok().build();
    }

    // Why: SSE는 best-effort다. 발행 실패로 5xx를 주면 이미 저장·게시된 결과를 FastAPI가 다시 보낸다.
    private void publishCompleted(AiReviewJob job) {
        try {
            eventBus.publish(new AiReviewCompleted(
                    job.getWorkspaceId(), job.getJobId(), job.mrIid(), Instant.now()));
        } catch (RuntimeException exception) {
            log.warn("AI 리뷰 SSE 발행에 실패했습니다: jobId={}", job.getJobId(), exception);
        }
    }
}
