package com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository;

import java.time.Instant;

public record GitLabCommitStatusResponse(
        Long statusId,
        String sha,
        String ref,
        String status,
        String name,
        String targetUrl,
        String description,
        Instant createdAt,
        Instant startedAt,
        Instant finishedAt,
        boolean allowFailure,
        Double coverage,
        Long pipelineId
) {
}
