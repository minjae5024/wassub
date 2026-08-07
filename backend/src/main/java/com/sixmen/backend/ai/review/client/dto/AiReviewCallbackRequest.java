package com.sixmen.backend.ai.review.client.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.Map;

/**
 * ③ FastAPI 결과 callback 본문.
 *
 * <p>{@code status}는 FastAPI의 값공간({@code "DONE"} / {@code "FAILED"})이며 Spring의
 * {@code AiReviewJobStatus}와 다르다. {@code DONE}은 skip을 <b>포함</b>하므로 {@code skipReason}으로
 * 갈라야 한다 — 매핑은 service가 한다.
 */
public record AiReviewCallbackRequest(
        @NotBlank String jobId,
        @NotBlank String jobType,
        Map<String, Object> target,
        @NotBlank String status,
        String skipReason,
        String errorCode,
        Map<String, Object> result
) {
}
