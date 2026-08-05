package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 목록용 투표 요약. 항목 상세 없이 참여 인원과 내 투표 여부만 담는다. */
public record PollSummaryResponse(
        @Schema(description = "투표 ID", example = "1") Long id,
        @Schema(description = "투표 제목", example = "회식 메뉴 정하기") String title,
        @Schema(description = "복수 선택 여부", example = "false") boolean multiSelect,
        @Schema(description = "익명 투표 여부", example = "false") boolean anonymous,
        @Schema(description = "종료 시각", example = "2026-08-10T09:00:00Z") Instant closesAt,
        @Schema(description = "종료 여부", example = "false") boolean closed,
        @Schema(description = "참여 인원", example = "5") long participantCount,
        @Schema(description = "내 투표 여부", example = "true") boolean myVoted
) {}
