package com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository;

import java.time.Instant;

public record GitLabCommitResponse(
        String sha,
        String shortSha,
        String title,
        String authorName,
        Instant authoredAt,
        Instant committedAt,
        String webUrl
) {
}
