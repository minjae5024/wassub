package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * 투표 생성 요청.
 *
 * @param options 선택 항목 텍스트 목록. 2~10개.
 * @param closesAt 종료 시각. 이 시각을 지나면 투표가 종료돼 결과만 보인다.
 */
public record PollCreateRequest(
        @Schema(description = "투표 제목", example = "회식 메뉴 정하기")
        @NotBlank(message = "투표 제목은 필수입니다.")
        @Size(max = 200, message = "투표 제목은 200자 이하여야 합니다.")
        String title,

        @Schema(description = "선택 항목(2~10개)", example = "[\"고기\", \"회\", \"치킨\"]")
        @NotNull(message = "선택 항목은 필수입니다.")
        @Size(min = 2, max = 10, message = "선택 항목은 2개 이상 10개 이하여야 합니다.")
        List<@NotBlank(message = "빈 선택 항목은 넣을 수 없습니다.")
                @Size(max = 100, message = "선택 항목은 100자 이하여야 합니다.") String> options,

        @Schema(description = "복수 선택 허용 여부", example = "false")
        boolean multiSelect,

        @Schema(description = "익명 투표 여부(참이면 결과에 투표자를 표시하지 않는다)", example = "false")
        boolean anonymous,

        @Schema(description = "종료 시각(미래여야 함)", example = "2026-08-10T09:00:00Z")
        @NotNull(message = "종료 시각은 필수입니다.")
        @Future(message = "종료 시각은 현재 이후여야 합니다.")
        Instant closesAt
) {}
