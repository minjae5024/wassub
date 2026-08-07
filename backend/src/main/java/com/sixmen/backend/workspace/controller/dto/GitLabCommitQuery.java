package com.sixmen.backend.workspace.controller.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;

public record GitLabCommitQuery(
        String refName,
        String path,
        String author,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant until,
        Boolean withStats,
        @Min(1) Integer page,
        @Min(1) @Max(100) Integer size
) {
}
