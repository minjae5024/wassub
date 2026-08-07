package com.sixmen.backend.workspace.controller.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record GitLabBranchQuery(
        String search,
        String regex,
        String sort,
        @Min(1) Integer page,
        @Min(1) @Max(100) Integer size
) {
}
