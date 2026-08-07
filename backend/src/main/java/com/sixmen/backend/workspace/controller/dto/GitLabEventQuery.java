package com.sixmen.backend.workspace.controller.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;

public record GitLabEventQuery(
        String action,
        String targetType,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant before,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant after,
        String sort,
        @Min(1) Integer page,
        @Min(1) @Max(100) Integer size
) {
}
