package com.sixmen.backend.workspace.controller.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record GitLabMergeRequestQuery(
        String state,
        String search,
        Long authorId,
        Long assigneeId,
        @Min(1) Integer page,
        @Min(1) @Max(100) Integer size
) {
}
