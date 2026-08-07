package com.sixmen.backend.ai.review.client;

import com.sixmen.backend.ai.review.client.dto.AiJobDispatchRequest;
import com.sixmen.backend.ai.review.config.AiReviewProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * ① Spring → FastAPI 작업 전달.
 *
 * <p>실패해도 예외를 올리지 않고 {@code false}만 반환한다 — 호출부가 트랜잭션 밖에서 결과를 보고
 * 상태를 전이한다. 예외를 올리면 "전달을 시도했다"는 기록까지 롤백돼 추적이 불가능해진다.
 * <b>재시도하지 않는다</b> — 다음 push가 새 job을 만든다.
 */
@Slf4j
@Component
public class AiReviewJobClient {

    private final RestClient aiReviewRestClient;
    private final AiReviewProperties properties;

    public AiReviewJobClient(RestClient aiReviewRestClient, AiReviewProperties properties) {
        this.aiReviewRestClient = aiReviewRestClient;
        this.properties = properties;
    }

    public boolean dispatch(AiJobDispatchRequest request) {
        try {
            aiReviewRestClient.post()
                    .uri("/internal/ai/jobs")
                    .header("X-Internal-Api-Key", properties.getOutboundApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception exception) {
            log.error("FastAPI AI 리뷰 작업 전달에 실패했습니다: jobId={}", request.jobId(), exception);
            return false;
        }
    }
}
