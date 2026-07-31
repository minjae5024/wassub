package com.sixmen.backend.ai.notice.dto;

import com.sixmen.backend.ai.notice.domain.NoticeAnalysisStatus;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;

/** PATCH 요청. status가 FAILED면 summary/keywords/actionRequired/deadline은 전부 null이다. */
public record NoticeAnalysisResultRequest(
        @NotNull NoticeAnalysisStatus status,
        String summary,
        List<String> keywords,
        Boolean actionRequired,
        LocalDate deadline
) {
}
