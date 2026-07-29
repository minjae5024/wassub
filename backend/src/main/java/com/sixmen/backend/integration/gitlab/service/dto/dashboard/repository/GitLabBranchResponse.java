package com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository;

public record GitLabBranchResponse(
        String name,
        GitLabBranchCommitResponse commit,
        boolean merged,
        boolean protectedBranch,
        boolean developersCanPush,
        boolean developersCanMerge,
        boolean canPush,
        boolean defaultBranch,
        String webUrl
) {
}
