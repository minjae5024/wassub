package com.sixmen.backend.ai.review.service;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.repository.AiReviewJobRepository;
import com.sixmen.backend.global.exception.BusinessException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 리뷰 작업의 <b>DB 상태 전이만</b> 담당한다. 외부 호출은 하지 않는다.
 *
 * <p>각 메서드가 곧 하나의 짧은 트랜잭션이다 — {@link AiReviewDispatcher}가 이들 사이에서
 * 트랜잭션 없이 FastAPI를 호출한다. DB 커넥션을 잡은 채 HTTP를 기다리면 커넥션 풀이 마른다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AiReviewDispatchService {

    public static final String JOB_TYPE_MR_REVIEW = "MR_REVIEW";

    private final AiReviewJobRepository repository;

    /** 작업을 PENDING_DELIVERY로 저장하고 저장된 작업을 돌려준다. */
    @Transactional
    public AiReviewJob createJob(Long workspaceId, Long projectId, Long mrIid, String headSha) {
        // Why: Map.of는 순서를 보장하지 않는다. JSONB를 눈으로 볼 일이 많아 키 순서를 고정한다.
        Map<String, Object> target = new LinkedHashMap<>();
        target.put("projectId", projectId);
        target.put("mrIid", mrIid);
        target.put("headSha", headSha);
        return repository.save(
                AiReviewJob.create(UUID.randomUUID().toString(), JOB_TYPE_MR_REVIEW, workspaceId, target));
    }

    /** FastAPI 전달 결과를 확정한다. 재시도하지 않으므로 실패는 곧 영구 실패다. */
    @Transactional
    public void markDelivered(String jobId, boolean accepted) {
        AiReviewJob job = repository.findByJobId(jobId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "AI 리뷰 작업을 찾을 수 없습니다."));
        if (accepted) {
            job.markSubmitted();
        } else {
            job.markFailed("DISPATCH_FAILED");
        }
    }
}
