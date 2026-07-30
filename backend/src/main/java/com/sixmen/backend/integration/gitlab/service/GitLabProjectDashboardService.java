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

/**
 * 대시보드 메인용 GitLab 프로젝트 요약 정보, 언어 비중, 멤버 목록 및 프로젝트 이벤트 조회 서비스.
 */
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
     * 워크스페이스 대시보드용 연동된 GitLab 프로젝트 요약 정보를 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @return 프로젝트 요약 정보 응답
     */
    public GitLabProjectResponse project(Long userId, Long workspaceId) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toProjectResponse(client.project(context.accessToken(), context.projectId()));
    }

    /**
     * 연동된 GitLab 프로젝트의 프로그래밍 언어 비중(백분율) 목록을 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @return 언어별 비중 응답 목록
     */
    public List<GitLabLanguageResponse> languages(Long userId, Long workspaceId) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toLanguageResponses(client.languages(context.accessToken(), context.projectId()));
    }

    /**
     * 연동된 GitLab 프로젝트 구성원(멤버) 목록을 페이징 정보와 함께 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @return 페이징 처리된 프로젝트 멤버 목록 응답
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
     * 조건(액션, 대상 타입, 날짜 범위 등)에 따라 필터링된 프로젝트 최근 활동 이력(Event) 목록을 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param query       프로젝트 이벤트 조회 조건 쿼리
     * @return 페이징 처리된 프로젝트 이벤트 목록 응답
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
