package com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest;

import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabFileChangeResponse;
import java.util.List;

public record GitLabMergeRequestChangesResponse(
        Long mergeRequestId,
        Long iid,
        List<GitLabFileChangeResponse> changes
) {
}
