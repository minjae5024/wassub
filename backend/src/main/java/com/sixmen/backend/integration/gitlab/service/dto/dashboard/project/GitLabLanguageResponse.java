package com.sixmen.backend.integration.gitlab.service.dto.dashboard.project;

public record GitLabLanguageResponse(
        String name,
        Double percentage
) {
}
