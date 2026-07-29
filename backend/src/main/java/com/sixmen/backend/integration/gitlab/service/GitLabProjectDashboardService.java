package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient;
import com.sixmen.backend.workspace.controller.dto.GitLabEventQuery;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabLanguageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabMemberResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectEventResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectResponse;
import com.sixmen.backend.integration.gitlab.service.mapper.GitLabProjectDashboardMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabProjectDashboardService {

    private static final int DEFAULT_PAGE = 1;
    private static final int DEFAULT_SIZE = 20;
    private static final int DEFAULT_MEMBER_SIZE = 100;

    private final WorkspaceGitLabContextService contextService;
    private final GitLabProjectDashboardClient client;
    private final GitLabProjectDashboardMapper mapper;

    /**
     * Returns the connected GitLab project summary for the workspace dashboard.
     */
    public GitLabProjectResponse project(Long userId, Long workspaceId) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toProjectResponse(client.project(context.accessToken(), context.projectId()));
    }

    /**
     * Returns the language breakdown for the connected GitLab project.
     */
    public List<GitLabLanguageResponse> languages(Long userId, Long workspaceId) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toLanguageResponses(client.languages(context.accessToken(), context.projectId()));
    }

    /**
     * Returns the connected GitLab project members with page metadata.
     */
    public GitLabPageResponse<GitLabMemberResponse> members(Long userId, Long workspaceId) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toMemberPage(client.members(
                context.accessToken(),
                context.projectId(),
                DEFAULT_PAGE,
                DEFAULT_MEMBER_SIZE
        ));
    }

    /**
     * Returns the connected GitLab project events filtered by the dashboard query.
     */
    public GitLabPageResponse<GitLabProjectEventResponse> events(
            Long userId,
            Long workspaceId,
            GitLabEventQuery query
    ) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toEventPage(client.events(
                context.accessToken(),
                context.projectId(),
                query.action(),
                query.targetType(),
                query.before(),
                query.after(),
                query.sort(),
                page(query.page()),
                size(query.size())
        ));
    }

    private int page(Integer page) {
        return page == null ? DEFAULT_PAGE : page;
    }

    private int size(Integer size) {
        return size == null ? DEFAULT_SIZE : size;
    }
}
