package com.sixmen.backend.integration.gitlab.service.dto.dashboard.project;

public record GitLabProjectEventPushDataResponse(
        Integer commitCount,
        String action,
        String refType,
        String commitFrom,
        String commitTo,
        String ref
) {
}
