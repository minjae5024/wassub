package com.sixmen.backend.ai.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.review.client.AiReviewJobClient;
import com.sixmen.backend.ai.review.domain.AiReviewJob;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * {@code @Async}는 Spring 프록시를 거쳐야 동작한다 — 단위 테스트에서 객체를 직접 만들면 동기로
 * 돈다. 실제 컨텍스트로 <b>비동기 실행이 실제로 일어나는지</b>를 확인한다.
 */
@SpringBootTest
@ActiveProfiles("test")
class AiReviewDispatcherAsyncTest {

    private static final Duration SLOW = Duration.ofSeconds(2);

    @Autowired private AiReviewDispatcher dispatcher;
    @MockitoBean private AiReviewDispatchService dispatchService;
    @MockitoBean private AiReviewJobClient jobClient;

    @Test
    @DisplayName("dispatchMrReview_FastAPI가 느림_호출자에게 즉시 반환한다")
    void dispatchMrReview_slowFastApi_returnsImmediatelyToCaller() throws Exception {
        AiReviewJob job = AiReviewJob.create("job-1", "MR_REVIEW", 5L,
                Map.of("projectId", 1373907L, "mrIid", 112L, "headSha", "e66e4e0e"));
        CountDownLatch finished = new CountDownLatch(1);
        when(dispatchService.createJob(5L, 1373907L, 112L, "e66e4e0e")).thenReturn(job);
        when(jobClient.dispatch(any())).thenAnswer(invocation -> {
            Thread.sleep(SLOW.toMillis());
            return true;
        });
        // markDelivered가 불리면 백그라운드 작업이 끝난 것이다.
        org.mockito.Mockito.doAnswer(invocation -> {
            finished.countDown();
            return null;
        }).when(dispatchService).markDelivered("job-1", true);

        Instant start = Instant.now();
        dispatcher.dispatchMrReview(5L, 1373907L, 112L, "e66e4e0e");
        Duration elapsed = Duration.between(start, Instant.now());

        // 호출은 즉시 돌아온다 — 웹훅이 FastAPI 지연에 묶이지 않는다.
        assertThat(elapsed).isLessThan(Duration.ofMillis(500));
        // 그리고 백그라운드에서 끝까지 진행된다.
        assertThat(finished.await(10, TimeUnit.SECONDS)).isTrue();
        verify(dispatchService).markDelivered("job-1", true);
    }
}
