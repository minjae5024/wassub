package com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository;

public record GitLabCommitStatsResponse(
        Integer additions,
        Integer deletions,
        Integer total
) {
}
