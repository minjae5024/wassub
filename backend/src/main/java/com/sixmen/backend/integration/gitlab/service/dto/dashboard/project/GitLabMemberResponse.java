package com.sixmen.backend.integration.gitlab.service.dto.dashboard.project;

import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabAccessLevelResponse;

public record GitLabMemberResponse(
        Long userId,
        String username,
        String name,
        String avatarUrl,
        GitLabAccessLevelResponse accessLevel
) {
}
