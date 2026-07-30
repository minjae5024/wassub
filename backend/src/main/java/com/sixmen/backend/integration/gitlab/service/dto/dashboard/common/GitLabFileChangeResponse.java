package com.sixmen.backend.integration.gitlab.service.dto.dashboard.common;

public record GitLabFileChangeResponse(
        String oldPath,
        String newPath,
        boolean newFile,
        boolean renamedFile,
        boolean deletedFile,
        String diff
) {
}
