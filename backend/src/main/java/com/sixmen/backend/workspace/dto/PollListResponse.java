package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 투표 목록 — 종료된 '결과'와 진행 중 투표를 분리해 담는다. */
public record PollListResponse(
        @Schema(description = "종료된 투표(결과). 최근 종료순") List<PollSummaryResponse> results,
        @Schema(description = "진행 중 투표. 종료 임박순") List<PollSummaryResponse> ongoing
) {}
