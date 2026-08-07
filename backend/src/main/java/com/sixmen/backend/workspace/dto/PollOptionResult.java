package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 항목별 집계 결과. 익명 투표면 {@code voters}는 빈 목록이다. */
public record PollOptionResult(
        @Schema(description = "항목 ID", example = "10") Long optionId,
        @Schema(description = "항목 내용", example = "고기") String content,
        @Schema(description = "득표 수", example = "3") long voteCount,
        @Schema(description = "투표자 표시명(익명이면 빈 목록)", example = "[\"김싸피\"]") List<String> voters
) {}
