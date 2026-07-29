package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.workspace.controller.dto.GitLabMergeRequestQuery;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestChangesResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
import com.sixmen.backend.integration.gitlab.service.mapper.GitLabMergeRequestDashboardMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabMergeRequestDashboardService {

    private static final int DEFAULT_PAGE = 1;
    private static final int DEFAULT_SIZE = 20;

    private final WorkspaceGitLabContextService contextService;
    private final GitLabMergeRequestDashboardClient client;
    private final GitLabMergeRequestDashboardMapper mapper;

    /**
     * Returns merge requests filtered for the connected workspace dashboard.
     */
    public GitLabPageResponse<GitLabMergeRequestResponse> list(
            Long userId,
            Long workspaceId,
            GitLabMergeRequestQuery query
    ) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toMergeRequestPage(client.list(
                context.accessToken(),
                context.projectId(),
                query.state(),
                query.search(),
                query.authorId(),
                query.assigneeId(),
                page(query.page()),
                size(query.size())
        ));
    }

    /**
     * Returns merge request detail by project-local iid.
     */
    public GitLabMergeRequestDetailResponse detail(Long userId, Long workspaceId, long iid) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toMergeRequestDetailResponse(client.detail(context.accessToken(), context.projectId(), iid));
    }

    /**
     * Returns merge request changes by project-local iid.
     */
    public GitLabMergeRequestChangesResponse changes(Long userId, Long workspaceId, long iid) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toMergeRequestChangesResponse(client.changes(context.accessToken(), context.projectId(), iid));
    }

    private int page(Integer page) {
        return page == null ? DEFAULT_PAGE : page;
    }

    private int size(Integer size) {
        return size == null ? DEFAULT_SIZE : size;
    }
}
