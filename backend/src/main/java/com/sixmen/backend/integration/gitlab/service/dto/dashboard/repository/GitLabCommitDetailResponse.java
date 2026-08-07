package com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository;

import java.time.Instant;

public record GitLabCommitDetailResponse(
        String sha,
        String shortSha,
        String title,
        String message,
        String authorName,
        String authorEmail,
        String committerName,
        String committerEmail,
        Instant authoredAt,
        Instant committedAt,
        String webUrl,
        GitLabCommitStatsResponse stats
) {
}
