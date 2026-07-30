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

/**
 * 대시보드용 GitLab MR (Merge Request) 목록, 상세 정보 및 변경 파일(diff) 조회 서비스.
 */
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
     * 연동된 워크스페이스 대시보드용 MR 목록을 조건(상태, 검색어, 작성자, 담당자)에 맞게 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param query       MR 조회 조건 쿼리
     * @return 페이징 처리된 MR 목록 응답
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
     * 프로젝트 내부 식별자(iid) 기반 MR 상세 정보를 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param iid         프로젝트 내 MR 번호 (iid)
     * @return MR 상세 정보 응답
     */
    public GitLabMergeRequestDetailResponse detail(Long userId, Long workspaceId, long iid) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toMergeRequestDetailResponse(client.detail(context.accessToken(), context.projectId(), iid));
    }

    /**
     * 프로젝트 내부 식별자(iid) 기반 MR 변경 파일 목록(diff)을 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param iid         프로젝트 내 MR 번호 (iid)
     * @return MR 변경사항(diff) 응답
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
