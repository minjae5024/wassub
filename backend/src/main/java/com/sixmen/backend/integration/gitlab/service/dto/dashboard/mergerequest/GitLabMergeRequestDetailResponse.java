package com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest;

import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import java.time.Instant;
import java.util.List;

public record GitLabMergeRequestDetailResponse(
        Long mergeRequestId,
        Long iid,
        String title,
        String state,
        GitLabUserResponse author,
        String webUrl,
        String mergeStatus,
        String sourceBranch,
        String targetBranch,
        List<GitLabUserResponse> assignees,
        List<GitLabUserResponse> reviewers,
        boolean draft,
        int userNotesCount,
        Instant createdAt,
        Instant updatedAt,
        Instant mergedAt,
        String detailedMergeStatus,
        boolean hasConflicts,
        boolean blockingDiscussionsResolved
) {
}
