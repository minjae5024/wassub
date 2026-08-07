package com.sixmen.backend.ai.notice.dto;

import com.sixmen.backend.ai.notice.domain.NoticeAnalysis;
import com.sixmen.backend.ai.notice.domain.NoticeAnalysisStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record NoticeAnalysisResponse(
        Long id,
        String channelId,
        Integer classNumber,
        String sourceUrl,
        NoticeAnalysisStatus status,
        String summary,
        List<String> keywords,
        Boolean actionRequired,
        LocalDate deadline,
        Instant createdAt,
        Instant analyzedAt
) {
    public static NoticeAnalysisResponse from(NoticeAnalysis entity) {
        return new NoticeAnalysisResponse(
                entity.getId(),
                entity.getChannelId(),
                entity.getClassNumber(),
                entity.getSourceUrl(),
                entity.getStatus(),
                entity.getSummary(),
                entity.getKeywords(),
                entity.getActionRequired(),
                entity.getDeadline(),
                entity.getCreatedAt(),
                entity.getAnalyzedAt()
        );
    }
}
