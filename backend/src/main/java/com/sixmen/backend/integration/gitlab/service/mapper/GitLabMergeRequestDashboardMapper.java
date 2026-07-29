package com.sixmen.backend.integration.gitlab.service.mapper;

import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabFileChangeResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestChangesResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class GitLabMergeRequestDashboardMapper {

    /**
     * Converts the raw merge request page into the public dashboard page response.
     */
    public GitLabPageResponse<GitLabMergeRequestResponse> toMergeRequestPage(
            GitLabPageResult<GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord> page
    ) {
        return new GitLabPageResponse<>(
                page.content().stream().map(this::toMergeRequestResponse).toList(),
                page.page(),
                page.size(),
                page.totalElements(),
                page.totalPages(),
                page.hasNext()
        );
    }

    /**
     * Converts a raw merge request into the list response contract.
     */
    public GitLabMergeRequestResponse toMergeRequestResponse(
            GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord mergeRequest
    ) {
        return new GitLabMergeRequestResponse(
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
                isNotBlocked(mergeRequest.blockingDiscussionsResolved())
        );
    }

    /**
     * Converts raw merge request detail into the detail response contract.
     */
    public GitLabMergeRequestDetailResponse toMergeRequestDetailResponse(
            GitLabMergeRequestDashboardClient.GitLabMergeRequestDetailRecord mergeRequest
    ) {
        return new GitLabMergeRequestDetailResponse(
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
                mergeRequest.mergedAt(),
                mergeRequest.detailedMergeStatus(),
                Boolean.TRUE.equals(mergeRequest.hasConflicts()),
                isNotBlocked(mergeRequest.blockingDiscussionsResolved())
        );
    }

    /**
     * Converts raw merge request changes into the change response contract.
     */
    public GitLabMergeRequestChangesResponse toMergeRequestChangesResponse(
            GitLabMergeRequestDashboardClient.GitLabMergeRequestChangesRecord changes
    ) {
        return new GitLabMergeRequestChangesResponse(
                changes.mergeRequestId(),
                changes.iid(),
                changes.changes().stream().map(change -> new GitLabFileChangeResponse(
                        change.oldPath(),
                        change.newPath(),
                        Boolean.TRUE.equals(change.newFile()),
                        Boolean.TRUE.equals(change.renamedFile()),
                        Boolean.TRUE.equals(change.deletedFile()),
                        change.diff()
                )).toList()
        );
    }

    // Why: 값이 없을 때 false로 두면 "미해결 코멘트로 막혀 있다"가 되어 없는 할 일을 만들어낸다.
    // 판단 근거가 없으면 막히지 않은 것으로 본다.
    private boolean isNotBlocked(Boolean blockingDiscussionsResolved) {
        return !Boolean.FALSE.equals(blockingDiscussionsResolved);
    }

    private List<GitLabUserResponse> toUserResponses(
            List<GitLabMergeRequestDashboardClient.GitLabUserRecord> users
    ) {
        if (users == null) {
            return List.of();
        }
        return users.stream().map(this::toUserResponse).toList();
    }

    private GitLabUserResponse toUserResponse(GitLabMergeRequestDashboardClient.GitLabUserRecord user) {
        if (user == null) {
            return null;
        }
        return new GitLabUserResponse(user.userId(), user.username(), user.name(), user.avatarUrl());
    }
}
