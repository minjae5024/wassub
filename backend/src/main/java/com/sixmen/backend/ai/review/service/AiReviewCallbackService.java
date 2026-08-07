package com.sixmen.backend.ai.review.service;

import com.sixmen.backend.ai.review.client.dto.AiReviewCallbackRequest;
import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.domain.AiReviewJobStatus;
import com.sixmen.backend.ai.review.repository.AiReviewJobRepository;
import com.sixmen.backend.global.exception.BusinessException;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * callback 결과의 <b>DB 반영만</b> 담당한다. GitLab 호출은 {@link AiReviewNoteService}가 한다.
 *
 * <p>각 메서드가 짧은 트랜잭션 하나다 — 컨트롤러가 이 사이에서 트랜잭션 없이 GitLab을 호출한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AiReviewCallbackService {

    /** 더 이상 후속 처리가 없는 상태. 중복 callback을 여기서 걸러낸다. */
    private static final Set<AiReviewJobStatus> SETTLED = Set.of(
            AiReviewJobStatus.COMPLETED, AiReviewJobStatus.SKIPPED, AiReviewJobStatus.FAILED);

    private final AiReviewJobRepository repository;

    /** 이미 종결된 작업인지. FastAPI가 최대 5회 재시도하므로 중복 수신이 정상 시나리오다. */
    public boolean isSettled(String jobId) {
        return repository.findByJobId(jobId)
                .map(job -> SETTLED.contains(job.getStatus()))
                .orElse(false);
    }

    /** 결과를 저장하고 갱신된 작업을 돌려준다. 상태는 skipReason·errorCode에 따라 갈린다. */
    @Transactional
    public AiReviewJob saveResult(AiReviewCallbackRequest request) {
        AiReviewJob job = findByJobId(request.jobId());
        job.applyResult(request.skipReason(), request.errorCode(), request.result());
        return job;
    }

    /** GitLab note 작성 완료를 확정한다. */
    @Transactional
    public void markCompleted(String jobId, Long noteId) {
        findByJobId(jobId).markCompleted(noteId);
    }

    private AiReviewJob findByJobId(String jobId) {
        return repository.findByJobId(jobId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "AI 리뷰 작업을 찾을 수 없습니다."));
    }
}
