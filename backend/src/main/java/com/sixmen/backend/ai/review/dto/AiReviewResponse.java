package com.sixmen.backend.ai.review.dto;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.domain.AiReviewJobStatus;
import java.util.Map;

/**
 * ④ AI 리뷰 조회 응답. 프런트가 {@code ai.review.completed} SSE를 받고 이 API로 본문을 가져온다.
 */
public record AiReviewResponse(
        String jobId,
        String jobType,
        Long mrIid,
        String headSha,
        AiReviewJobStatus status,
        Map<String, Object> review,
        Long gitlabNoteId,
        String skipReason,
        String errorCode
) {

    public static AiReviewResponse from(AiReviewJob job) {
        return new AiReviewResponse(
                job.getJobId(),
                job.getJobType(),
                job.mrIid(),
                job.headSha(),
                job.getStatus(),
                job.getReviewResult(),
                job.getGitlabNoteId(),
                job.getSkipReason(),
                job.getErrorCode()
        );
    }
}
