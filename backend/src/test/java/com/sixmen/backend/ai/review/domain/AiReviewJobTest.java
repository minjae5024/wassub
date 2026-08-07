package com.sixmen.backend.ai.review.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiReviewJobTest {

    private static final Map<String, Object> TARGET =
            Map.of("projectId", 1373907L, "mrIid", 112L, "headSha", "e66e4e0e");

    private AiReviewJob newJob() {
        return AiReviewJob.create("job-1", "MR_REVIEW", 5L, TARGET);
    }

    @Test
    @DisplayName("create_새 작업 생성_PENDING_DELIVERY로 시작한다")
    void create_newJob_startsAsPendingDelivery() {
        AiReviewJob job = newJob();

        assertThat(job.getStatus()).isEqualTo(AiReviewJobStatus.PENDING_DELIVERY);
        assertThat(job.getJobId()).isEqualTo("job-1");
        assertThat(job.getWorkspaceId()).isEqualTo(5L);
        assertThat(job.getCreatedAt()).isNotNull();
        assertThat(job.getUpdatedAt()).isNotNull();
    }

    @Test
    @DisplayName("target 편의 메서드_JSONB 맵에서 식별자를 꺼낸다")
    void targetAccessors_extractIdentifiersFromJsonb() {
        AiReviewJob job = newJob();

        assertThat(job.projectId()).isEqualTo(1373907L);
        assertThat(job.mrIid()).isEqualTo(112L);
        assertThat(job.headSha()).isEqualTo("e66e4e0e");
    }

    @Test
    @DisplayName("target 편의 메서드_Jackson이 Integer로 역직렬화한 값_Long으로 변환한다")
    void targetAccessors_integerValuesFromJackson_convertToLong() {
        // Why: JSONB를 다시 읽으면 Jackson이 작은 수를 Integer로 준다. (Long) 캐스팅은 ClassCastException.
        AiReviewJob job = AiReviewJob.create("job-2", "MR_REVIEW", 5L,
                Map.of("projectId", 17, "mrIid", 42, "headSha", "abc"));

        assertThat(job.projectId()).isEqualTo(17L);
        assertThat(job.mrIid()).isEqualTo(42L);
    }

    @Test
    @DisplayName("markSubmitted_FastAPI가 202 응답_SUBMITTED로 전이하고 시각을 남긴다")
    void markSubmitted_acceptedByFastApi_transitionsToSubmitted() {
        AiReviewJob job = newJob();

        job.markSubmitted();

        assertThat(job.getStatus()).isEqualTo(AiReviewJobStatus.SUBMITTED);
        assertThat(job.getSubmittedAt()).isNotNull();
    }

    @Test
    @DisplayName("markFailed_전달 실패_FAILED로 전이하고 errorCode를 남긴다")
    void markFailed_deliveryFailed_transitionsToFailed() {
        AiReviewJob job = newJob();

        job.markFailed("DISPATCH_FAILED");

        assertThat(job.getStatus()).isEqualTo(AiReviewJobStatus.FAILED);
        assertThat(job.getErrorCode()).isEqualTo("DISPATCH_FAILED");
    }

    @Test
    @DisplayName("applyResult_리뷰 성공_RESULT_RECEIVED로 전이하고 결과를 저장한다")
    void applyResult_reviewed_transitionsToResultReceived() {
        AiReviewJob job = newJob();
        job.markSubmitted();
        Map<String, Object> result = Map.of("markdown", "## 리뷰", "data", Map.of());

        job.applyResult(null, null, result);

        assertThat(job.getStatus()).isEqualTo(AiReviewJobStatus.RESULT_RECEIVED);
        assertThat(job.getReviewResult()).isEqualTo(result);
        assertThat(job.getResultReceivedAt()).isNotNull();
    }

    @Test
    @DisplayName("applyResult_skipReason 있음_SKIPPED로 전이한다")
    void applyResult_withSkipReason_transitionsToSkipped() {
        AiReviewJob job = newJob();
        job.markSubmitted();

        job.applyResult("no_files", null, Map.of("markdown", "", "data", Map.of()));

        assertThat(job.getStatus()).isEqualTo(AiReviewJobStatus.SKIPPED);
        assertThat(job.getSkipReason()).isEqualTo("no_files");
    }

    @Test
    @DisplayName("applyResult_errorCode 있음_FAILED로 전이한다")
    void applyResult_withErrorCode_transitionsToFailed() {
        AiReviewJob job = newJob();
        job.markSubmitted();

        job.applyResult(null, "CONTEXT_TOO_LONG", null);

        assertThat(job.getStatus()).isEqualTo(AiReviewJobStatus.FAILED);
        assertThat(job.getErrorCode()).isEqualTo("CONTEXT_TOO_LONG");
    }

    @Test
    @DisplayName("markCompleted_note 작성 성공_COMPLETED로 전이하고 noteId를 저장한다")
    void markCompleted_notePublished_transitionsToCompleted() {
        AiReviewJob job = newJob();
        job.markSubmitted();
        job.applyResult(null, null, Map.of("markdown", "## 리뷰"));

        job.markCompleted(921L);

        assertThat(job.getStatus()).isEqualTo(AiReviewJobStatus.COMPLETED);
        assertThat(job.getGitlabNoteId()).isEqualTo(921L);
        assertThat(job.getCompletedAt()).isNotNull();
    }
}
