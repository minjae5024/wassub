package com.sixmen.backend.integration.gitlab.service.mapper;

import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabAccessLevelResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabFileChangeResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabBranchCommitResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabBranchResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitStatsResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitStatusResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabProtectedBranchResponse;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class GitLabRepositoryDashboardMapper {

    /**
     * Converts the raw commit page into the public dashboard page response.
     */
    public GitLabPageResponse<GitLabCommitResponse> toCommitPage(
            GitLabPageResult<GitLabRepositoryDashboardClient.GitLabCommitRecord> page
    ) {
        return new GitLabPageResponse<>(
                page.content().stream().map(this::toCommitResponse).toList(),
                page.page(),
                page.size(),
                page.totalElements(),
                page.totalPages(),
                page.hasNext()
        );
    }

    /**
     * Converts a raw GitLab commit into the list response contract.
     */
    public GitLabCommitResponse toCommitResponse(GitLabRepositoryDashboardClient.GitLabCommitRecord commit) {
        return new GitLabCommitResponse(
                commit.sha(),
                commit.shortSha(),
                commit.title(),
                commit.authorName(),
                commit.authoredAt(),
                commit.committedAt(),
                commit.webUrl()
        );
    }

    /**
     * Converts a raw GitLab commit detail into the detail response contract.
     */
    public GitLabCommitDetailResponse toCommitDetailResponse(
            GitLabRepositoryDashboardClient.GitLabCommitDetailRecord commit
    ) {
        return new GitLabCommitDetailResponse(
                commit.sha(),
                commit.shortSha(),
                commit.title(),
                commit.message(),
                commit.authorName(),
                commit.authorEmail(),
                commit.committerName(),
                commit.committerEmail(),
                commit.authoredAt(),
                commit.committedAt(),
                commit.webUrl(),
                toCommitStatsResponse(commit.stats())
        );
    }

    /**
     * Converts raw GitLab file changes into the dashboard file change list.
     */
    public List<GitLabFileChangeResponse> toFileChangeResponses(
            List<GitLabRepositoryDashboardClient.GitLabFileChangeRecord> changes
    ) {
        return changes.stream()
                .map(change -> new GitLabFileChangeResponse(
                        change.oldPath(),
                        change.newPath(),
                        Boolean.TRUE.equals(change.newFile()),
                        Boolean.TRUE.equals(change.renamedFile()),
                        Boolean.TRUE.equals(change.deletedFile()),
                        change.diff()
                ))
                .toList();
    }

    /**
     * Converts connected commit merge requests into the shared merge request list contract.
     */
    public List<GitLabMergeRequestResponse> toMergeRequestResponses(
            List<GitLabRepositoryDashboardClient.GitLabCommitMergeRequestRecord> mergeRequests
    ) {
        return mergeRequests.stream()
                .map(mergeRequest -> new GitLabMergeRequestResponse(
                        mergeRequest.mergeRequestId(),
                        mergeRequest.iid(),
                        mergeRequest.title(),
                        mergeRequest.state(),
                        toUserResponse(mergeRequest.author()),
                        mergeRequest.webUrl(),
                        mergeRequest.mergeStatus(),
                        mergeRequest.sourceBranch(),
                        mergeRequest.targetBranch(),
                        toUserResponses(mergeRequest.assignees()),
                        toUserResponses(mergeRequest.reviewers()),
                        Boolean.TRUE.equals(mergeRequest.draft()),
                        mergeRequest.userNotesCount() == null ? 0 : mergeRequest.userNotesCount(),
                        mergeRequest.createdAt(),
                        mergeRequest.updatedAt(),
                        mergeRequest.detailedMergeStatus(),
                        Boolean.TRUE.equals(mergeRequest.hasConflicts()),
                        !Boolean.FALSE.equals(mergeRequest.blockingDiscussionsResolved())
                ))
                .toList();
    }

    /**
     * Converts a raw commit status page into the public dashboard page response.
     */
    public GitLabPageResponse<GitLabCommitStatusResponse> toCommitStatusPage(
            GitLabPageResult<GitLabRepositoryDashboardClient.GitLabCommitStatusRecord> page
    ) {
        return new GitLabPageResponse<>(
                page.content().stream().map(this::toCommitStatusResponse).toList(),
                page.page(),
                page.size(),
                page.totalElements(),
                page.totalPages(),
                page.hasNext()
        );
    }

    /**
     * Converts a raw branch page into the public dashboard page response.
     */
    public GitLabPageResponse<GitLabBranchResponse> toBranchPage(
            GitLabPageResult<GitLabRepositoryDashboardClient.GitLabBranchRecord> page
    ) {
        return new GitLabPageResponse<>(
                page.content().stream().map(this::toBranchResponse).toList(),
                page.page(),
                page.size(),
                page.totalElements(),
                page.totalPages(),
                page.hasNext()
        );
    }

    /**
     * Converts a raw branch into the branch response contract.
     */
    public GitLabBranchResponse toBranchResponse(GitLabRepositoryDashboardClient.GitLabBranchRecord branch) {
        return new GitLabBranchResponse(
                branch.name(),
                toBranchCommitResponse(branch.commit()),
                branch.merged(),
                branch.protectedBranch(),
                branch.developersCanPush(),
                branch.developersCanMerge(),
                branch.canPush(),
                branch.defaultBranch(),
                branch.webUrl()
        );
    }

    /**
     * Converts protected branches into the public dashboard protected branch list.
     */
    public List<GitLabProtectedBranchResponse> toProtectedBranchResponses(
            List<GitLabRepositoryDashboardClient.GitLabProtectedBranchRecord> branches
    ) {
        return branches.stream()
                .map(branch -> new GitLabProtectedBranchResponse(
                        branch.name(),
                        toAccessLevelResponses(branch.pushAccessLevels()),
                        toAccessLevelResponses(branch.mergeAccessLevels()),
                        Boolean.TRUE.equals(branch.allowForcePush()),
                        Boolean.TRUE.equals(branch.codeOwnerApprovalRequired()),
                        Boolean.TRUE.equals(branch.inherited())
                ))
                .toList();
    }

    private GitLabCommitStatsResponse toCommitStatsResponse(
            GitLabRepositoryDashboardClient.GitLabCommitStatsRecord stats
    ) {
        if (stats == null) {
            return null;
        }
        return new GitLabCommitStatsResponse(stats.additions(), stats.deletions(), stats.total());
    }

    private GitLabCommitStatusResponse toCommitStatusResponse(
            GitLabRepositoryDashboardClient.GitLabCommitStatusRecord status
    ) {
        return new GitLabCommitStatusResponse(
                status.statusId(),
                status.sha(),
                status.ref(),
                status.status(),
                status.name(),
                status.targetUrl(),
                status.description(),
                status.createdAt(),
                status.startedAt(),
                status.finishedAt(),
                status.allowFailure(),
                status.coverage(),
                status.pipeline() == null ? null : status.pipeline().pipelineId()
        );
    }

    private GitLabBranchCommitResponse toBranchCommitResponse(
            GitLabRepositoryDashboardClient.GitLabBranchCommitRecord commit
    ) {
        if (commit == null) {
            return null;
        }
        return new GitLabBranchCommitResponse(
                commit.sha(),
                commit.shortSha(),
                commit.title(),
                commit.authorName(),
                commit.createdAt()
        );
    }

    private List<GitLabAccessLevelResponse> toAccessLevelResponses(
            List<GitLabRepositoryDashboardClient.GitLabAccessLevelRecord> accessLevels
    ) {
        if (accessLevels == null) {
            return List.of();
        }
        return accessLevels.stream()
                .map(level -> new GitLabAccessLevelResponse(level.accessLevel(), level.accessLevelDescription()))
                .toList();
    }

    private List<GitLabUserResponse> toUserResponses(
            List<GitLabRepositoryDashboardClient.GitLabUserRecord> users
    ) {
        if (users == null) {
            return List.of();
        }
        return users.stream().map(this::toUserResponse).toList();
    }

    private GitLabUserResponse toUserResponse(GitLabRepositoryDashboardClient.GitLabUserRecord user) {
        if (user == null) {
            return null;
        }
        return new GitLabUserResponse(user.userId(), user.username(), user.name(), user.avatarUrl());
    }
}
