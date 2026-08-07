package com.sixmen.backend.ai.buildlog.dto;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.domain.AiReviewJobStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;

/**
 * 빌드 로그 AI 분석의 상태와 결과.
 *
 * <p>분석 요청({@code POST .../analysis})의 응답이면서, 빌드 상세(3단)의 {@code aiAnalysis} 필드
 * 이기도 하다. <b>같은 모양을 쓰는 이유</b>: 새로고침하면 SSE 이력이 없어 "분석 중인지 아직 안
 * 눌렀는지"를 구분할 수 없다. 상세 조회가 상태를 함께 주면 화면이 자기 힘으로 복원된다.
 *
 * <p><b>이 패키지에 있는 이유</b>: 담긴 값이 전부 AI 파트가 준 것이다 — 상태 기계와
 * snake_case {@code data}가 그쪽 계약이다(ADR-0018).
 *
 * <p>{@code aiAnalysis} 자체가 {@code null}이면 <b>아직 아무도 분석을 요청하지 않은 빌드</b>다.
 *
 * @param status     {@code PENDING_DELIVERY}·{@code SUBMITTED}는 진행 중, {@code RESULT_RECEIVED}·
 *                   {@code COMPLETED}는 결과 있음, {@code SKIPPED}·{@code FAILED}는 결과 없음
 * @param markdown   화면에 그대로 렌더하는 분석 본문. 결과 전에는 {@code null}
 * @param data       {@code summary}·{@code failing_file}·{@code root_cause}·{@code suggested_fix}.
 *                   AI가 <b>snake_case</b>로 준 것을 가공하지 않고 넘긴다
 * @param errorCode  실패 사유. {@code DISPATCH_FAILED}는 FastAPI에 전달조차 못 한 경우다
 */
public record BuildLogAnalysisResponse(
        String jobId,
        AiReviewJobStatus status,
        String markdown,
        @Schema(description = "AI가 준 구조화 필드. 키는 snake_case다")
        Map<String, Object> data,
        String skipReason,
        String errorCode,
        Instant requestedAt
) {

    private static final String RESULT_MARKDOWN = "markdown";
    private static final String RESULT_DATA = "data";

    public static BuildLogAnalysisResponse from(AiReviewJob job) {
        Map<String, Object> result = job.getReviewResult();
        return new BuildLogAnalysisResponse(
                job.getJobId(),
                job.getStatus(),
                result == null ? null : asString(result.get(RESULT_MARKDOWN)),
                result == null ? null : asMap(result.get(RESULT_DATA)),
                job.getSkipReason(),
                job.getErrorCode(),
                job.getCreatedAt());
    }

    private static String asString(Object value) {
        return value instanceof String text ? text : null;
    }

    // Why: jsonb를 다시 읽은 값이라 모양을 보장할 수 없다. AI가 계약과 다른 것을 보내도 상세 조회
    // 전체가 500이 되면 안 되므로, 기대한 모양이 아니면 비운다.
    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }
}
