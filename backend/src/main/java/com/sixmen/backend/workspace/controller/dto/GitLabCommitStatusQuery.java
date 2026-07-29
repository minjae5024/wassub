package com.sixmen.backend.workspace.controller.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record GitLabCommitStatusQuery(
        String ref,
        String stage,
        String name,
        Long pipelineId,
        Boolean all,
        @Min(1) Integer page,
        @Min(1) @Max(100) Integer size
) {
}
