package com.sixmen.backend.integration.gitlab.service.dto.dashboard.common;

public record GitLabAccessLevelResponse(
        Integer accessLevel,
        String accessLevelDescription
) {
}
