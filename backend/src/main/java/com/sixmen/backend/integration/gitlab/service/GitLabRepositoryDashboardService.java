package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient;
import com.sixmen.backend.workspace.controller.dto.GitLabBranchQuery;
import com.sixmen.backend.workspace.controller.dto.GitLabCommitQuery;
import com.sixmen.backend.workspace.controller.dto.GitLabCommitStatusQuery;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabFileChangeResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabBranchResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitStatusResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabProtectedBranchResponse;
import com.sixmen.backend.integration.gitlab.service.mapper.GitLabRepositoryDashboardMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabRepositoryDashboardService {

    private static final int DEFAULT_PAGE = 1;
    private static final int DEFAULT_SIZE = 20;

    private final WorkspaceGitLabContextService contextService;
    private final GitLabRepositoryDashboardClient client;
    private final GitLabRepositoryDashboardMapper mapper;

    /**
     * Returns a paged commit list for the connected workspace repository.
     */
    public GitLabPageResponse<GitLabCommitResponse> commits(Long userId, Long workspaceId, GitLabCommitQuery query) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toCommitPage(client.commits(
                context.accessToken(),
                context.projectId(),
                query.refName(),
                query.path(),
                query.author(),
                query.since(),
                query.until(),
                query.withStats(),
                page(query.page()),
                size(query.size())
        ));
    }

    /**
     * Returns commit detail for the given sha.
     */
    public GitLabCommitDetailResponse detail(Long userId, Long workspaceId, String sha) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toCommitDetailResponse(client.commitDetail(context.accessToken(), context.projectId(), sha));
    }

    /**
     * Returns the commit diff file list for the given sha.
     */
    public List<GitLabFileChangeResponse> diff(Long userId, Long workspaceId, String sha) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toFileChangeResponses(client.diff(context.accessToken(), context.projectId(), sha));
    }

    /**
     * Returns merge requests connected to the given commit sha.
     */
    public List<GitLabMergeRequestResponse> mergeRequests(Long userId, Long workspaceId, String sha) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toMergeRequestResponses(client.mergeRequests(context.accessToken(), context.projectId(), sha));
    }

    /**
     * Returns commit statuses filtered for the repository dashboard.
     */
    public GitLabPageResponse<GitLabCommitStatusResponse> statuses(
            Long userId,
            Long workspaceId,
            String sha,
            GitLabCommitStatusQuery query
    ) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toCommitStatusPage(client.statuses(
                context.accessToken(),
                context.projectId(),
                sha,
                query.ref(),
                query.stage(),
                query.name(),
                query.pipelineId(),
                query.all(),
                page(query.page()),
                size(query.size())
        ));
    }

    /**
     * Returns branches filtered for the repository dashboard.
     */
    public GitLabPageResponse<GitLabBranchResponse> branches(
            Long userId,
            Long workspaceId,
            GitLabBranchQuery query
    ) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toBranchPage(client.branches(
                context.accessToken(),
                context.projectId(),
                query.search(),
                query.regex(),
                query.sort(),
                page(query.page()),
                size(query.size())
        ));
    }

    /**
     * Returns protected branches filtered for the repository dashboard.
     */
    public List<GitLabProtectedBranchResponse> protectedBranches(Long userId, Long workspaceId, String search) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toProtectedBranchResponses(client.protectedBranches(
                context.accessToken(),
                context.projectId(),
                search
        ));
    }

    private int page(Integer page) {
        return page == null ? DEFAULT_PAGE : page;
    }

    private int size(Integer size) {
        return size == null ? DEFAULT_SIZE : size;
    }
}
