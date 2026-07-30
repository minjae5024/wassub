package com.sixmen.backend.integration.gitlab.service.dto.dashboard.project;

import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import java.time.Instant;

public record GitLabProjectEventResponse(
        Long eventId,
        String actionName,
        Long targetId,
        String targetType,
        String targetTitle,
        GitLabUserResponse author,
        Instant createdAt,
        GitLabProjectEventPushDataResponse pushData
) {
}
