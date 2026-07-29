package com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository;

import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabAccessLevelResponse;
import java.util.List;

public record GitLabProtectedBranchResponse(
        String name,
        List<GitLabAccessLevelResponse> pushAccessLevels,
        List<GitLabAccessLevelResponse> mergeAccessLevels,
        boolean allowForcePush,
        boolean codeOwnerApprovalRequired,
        boolean inherited
) {
}
