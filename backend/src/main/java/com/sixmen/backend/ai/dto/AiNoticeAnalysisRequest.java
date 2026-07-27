package com.sixmen.backend.ai.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * {@code POST /api/ai/notices} 요청 본문.
 */
public record AiNoticeAnalysisRequest(
        @NotBlank String text
) {
}
