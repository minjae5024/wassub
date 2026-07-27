package com.sixmen.backend.ai.dto;

import com.sixmen.backend.ai.entity.AiNoticeAnalysis;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * {@code POST /api/ai/notices} 응답 본문.
 */
public record AiNoticeAnalysisResponse(
        Long id,
        String rawText,
        boolean important,
        LocalDateTime deadline,
        String summary,
        List<String> keywords,
        Instant createdAt
) {

    public static AiNoticeAnalysisResponse from(AiNoticeAnalysis entity) {
        return new AiNoticeAnalysisResponse(
                entity.getId(),
                entity.getRawText(),
                entity.isImportant(),
                entity.getDeadline(),
                entity.getSummary(),
                entity.getKeywords(),
                entity.getCreatedAt()
        );
    }
}
