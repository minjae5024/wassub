package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 투표 요청. 재투표 시 기존 선택을 이 목록으로 교체한다.
 *
 * <p>단일 선택 투표에서 2개 이상을 보내면 서비스가 400으로 거부한다.
 */
public record PollVoteRequest(
        @Schema(description = "선택한 항목 ID 목록", example = "[10]")
        @NotEmpty(message = "한 개 이상 선택해야 합니다.")
        List<Long> optionIds
) {}
