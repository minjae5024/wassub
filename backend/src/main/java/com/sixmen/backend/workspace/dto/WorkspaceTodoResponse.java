package com.sixmen.backend.workspace.dto;

import com.sixmen.backend.workspace.domain.WorkspaceTodo;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/** 팀 공용 To-Do 응답. */
public record WorkspaceTodoResponse(
        @Schema(description = "할 일 ID", example = "1") Long id,
        @Schema(description = "할 일 내용", example = "PR 리뷰 남기기") String content,
        @Schema(description = "완료 여부", example = "false") boolean done,
        @Schema(description = "마감일(없으면 null)", example = "2026-08-10") LocalDate dueDate,
        @Schema(description = "표시 순서(오름차순)", example = "0") int sortOrder
) {
    public static WorkspaceTodoResponse from(WorkspaceTodo todo) {
        return new WorkspaceTodoResponse(
                todo.getId(), todo.getContent(), todo.isDone(), todo.getDueDate(), todo.getSortOrder());
    }
}
