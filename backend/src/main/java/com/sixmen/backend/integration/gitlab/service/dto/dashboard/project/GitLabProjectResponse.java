package com.sixmen.backend.integration.gitlab.service.dto.dashboard.project;

import java.time.Instant;

public record GitLabProjectResponse(
        Long projectId,
        String name,
        String pathWithNamespace,
        String description,
        String defaultBranch,
        String visibility,
        boolean archived,
        Instant lastActivityAt,
        String webUrl
) {
}
