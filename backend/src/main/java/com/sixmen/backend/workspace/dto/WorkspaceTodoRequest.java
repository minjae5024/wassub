package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * To-Do 생성 요청.
 *
 * @param dueDate 마감일(선택). 없으면 null. 과거 날짜도 허용한다.
 */
public record WorkspaceTodoRequest(
        @Schema(description = "할 일 내용", example = "PR 리뷰 남기기")
        @NotBlank(message = "할 일 내용은 필수입니다.")
        @Size(max = 500, message = "할 일 내용은 500자 이하여야 합니다.")
        String content,

        @Schema(description = "마감일(선택, yyyy-MM-dd)", example = "2026-08-10")
        LocalDate dueDate
) {}
