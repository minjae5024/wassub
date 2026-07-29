package com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository;

import java.time.Instant;

public record GitLabBranchCommitResponse(
        String sha,
        String shortSha,
        String title,
        String authorName,
        Instant createdAt
) {
}
