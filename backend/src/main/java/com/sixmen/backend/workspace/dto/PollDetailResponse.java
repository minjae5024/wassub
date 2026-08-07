package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** 투표 상세 — 항목별 집계 + 내 선택. */
public record PollDetailResponse(
        @Schema(description = "투표 ID", example = "1") Long id,
        @Schema(description = "투표 제목", example = "회식 메뉴 정하기") String title,
        @Schema(description = "복수 선택 여부", example = "false") boolean multiSelect,
        @Schema(description = "익명 투표 여부", example = "false") boolean anonymous,
        @Schema(description = "종료 시각", example = "2026-08-10T09:00:00Z") Instant closesAt,
        @Schema(description = "종료 여부", example = "false") boolean closed,
        @Schema(description = "생성자 사용자 ID", example = "7") Long creatorUserId,
        @Schema(description = "항목별 집계") List<PollOptionResult> options,
        @Schema(description = "내가 선택한 항목 ID 목록", example = "[10]") List<Long> mySelectedOptionIds
) {}
