package com.sixmen.backend.ai.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.review.client.AiReviewJobClient;
import com.sixmen.backend.ai.review.client.dto.AiJobDispatchRequest;
import com.sixmen.backend.ai.review.domain.AiReviewJob;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AiReviewDispatcherTest {

    @Mock private AiReviewDispatchService dispatchService;
    @Mock private AiReviewJobClient jobClient;
    @InjectMocks private AiReviewDispatcher dispatcher;

    @Test
    @DisplayName("dispatchMrReview_FastAPI가 접수_저장 후 전달하고 SUBMITTED로 확정한다")
    void dispatchMrReview_accepted_savesThenDispatchesThenMarksDelivered() {
        AiReviewJob job = AiReviewJob.create("job-1", "MR_REVIEW", 5L,
                Map.of("projectId", 1373907L, "mrIid", 112L, "headSha", "e66e4e0e"));
        when(dispatchService.createJob(5L, 1373907L, 112L, "e66e4e0e")).thenReturn(job);
        when(jobClient.dispatch(any())).thenReturn(true);

        dispatcher.dispatchMrReview(5L, 1373907L, 112L, "e66e4e0e");

        ArgumentCaptor<AiJobDispatchRequest> captor = ArgumentCaptor.forClass(AiJobDispatchRequest.class);
        verify(jobClient).dispatch(captor.capture());
        assertThat(captor.getValue().jobId()).isEqualTo("job-1");
        assertThat(captor.getValue().jobType()).isEqualTo("MR_REVIEW");
        assertThat(captor.getValue().target()).containsEntry("headSha", "e66e4e0e");
        verify(dispatchService).markDelivered("job-1", true);
    }

    @Test
    @DisplayName("dispatchMrReview_FastAPI 전달 실패_markDelivered(false)로 FAILED 처리한다")
    void dispatchMrReview_deliveryFailed_marksFailed() {
        AiReviewJob job = AiReviewJob.create("job-2", "MR_REVIEW", 5L,
                Map.of("projectId", 1373907L, "mrIid", 112L, "headSha", "abc"));
        when(dispatchService.createJob(5L, 1373907L, 112L, "abc")).thenReturn(job);
        when(jobClient.dispatch(any())).thenReturn(false);

        dispatcher.dispatchMrReview(5L, 1373907L, 112L, "abc");

        verify(dispatchService).markDelivered("job-2", false);
    }
}
