package com.sixmen.backend.integration.gitlab.service.dto.dashboard.common;

public record GitLabUserResponse(
        Long userId,
        String username,
        String name,
        String avatarUrl
) {
}
