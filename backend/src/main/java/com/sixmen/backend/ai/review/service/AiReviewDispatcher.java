package com.sixmen.backend.ai.review.service;

import com.sixmen.backend.ai.review.client.AiReviewJobClient;
import com.sixmen.backend.ai.review.client.dto.AiJobDispatchRequest;
import com.sixmen.backend.ai.review.domain.AiReviewJob;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 저장 → FastAPI 전달 → 상태 확정을 조립한다.
 *
 * <p><b>이 클래스에 {@code @Transactional}을 붙이면 안 된다.</b> 붙이는 순간 안쪽 트랜잭션이
 * 참여(join)해버려 FastAPI 호출이 트랜잭션 안으로 들어온다. 경계를 쪼갠 의미가 사라진다.
 *
 * <p><b>{@code @Async}인 이유</b>: 이 메서드는 웹훅 수신 스레드에서 불린다. 동기로 두면 FastAPI가
 * 느리거나 죽었을 때 GitLab 웹훅 응답이 최대 6초(connect 3s + read 3s) 묶인다. GitLab은 응답이
 * 늦으면 재전송하고 연속 실패하면 훅을 자동 비활성화하는데, 그러면 AI 리뷰뿐 아니라 대시보드
 * SSE까지 함께 끊긴다. {@code GitLabWebhookLatencyTest}가 이를 회귀로 묶어둔다.
 *
 * <p>{@code @TransactionalEventListener(AFTER_COMMIT)}까지는 쓰지 않는다 — 그것이 막는 "전달 실패가
 * DB 저장을 롤백시키는 것"은 {@link AiReviewJobClient}가 예외를 삼키므로 이미 해결됐다.
 * 웹훅 수신 경로에 트랜잭션이 없어 {@code AFTER_COMMIT}은 발화 시점도 보장하지 못한다.
 */
@Component
@RequiredArgsConstructor
public class AiReviewDispatcher {

    private final AiReviewDispatchService dispatchService;
    private final AiReviewJobClient jobClient;

    /**
     * MR 리뷰 작업을 만들어 FastAPI에 넘긴다.
     *
     * <p>반환값이 <b>{@code void}</b>다 — Spring {@code @Async}는 {@code void}와 {@code Future}만
     * 허용한다({@code String}을 반환하면 기동 시 {@code IllegalArgumentException}).
     */
    @Async
    public void dispatchMrReview(Long workspaceId, Long projectId, Long mrIid, String headSha) {
        AiReviewJob job = dispatchService.createJob(workspaceId, projectId, mrIid, headSha);
        boolean accepted = jobClient.dispatch(new AiJobDispatchRequest(
                job.getJobId(), job.getJobType(), job.getWorkspaceId(), job.getTarget()));
        dispatchService.markDelivered(job.getJobId(), accepted);
    }
}
