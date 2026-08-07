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

/**
 * 대시보드용 레포지토리 정보 (커밋 목록, 커밋 상세/diff, 파이프라인 상태, 브랜치 목록) 조회 서비스.
 */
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
     * 연동된 레포지토리의 커밋 목록을 필터 조건(브랜치/태그, 경로, 작성자, 기간)에 따라 페이징 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param query       커밋 조회 조건 쿼리
     * @return 페이징 처리된 커밋 목록 응답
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
     * 특정 커밋 해시(SHA)의 상세 정보를 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param sha         커밋 해시 (SHA)
     * @return 커밋 상세 정보 응답
     */
    public GitLabCommitDetailResponse detail(Long userId, Long workspaceId, String sha) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toCommitDetailResponse(client.commitDetail(context.accessToken(), context.projectId(), sha));
    }

    /**
     * 특정 커밋 해시(SHA)의 코드 변경 파일 목록(diff)을 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param sha         커밋 해시 (SHA)
     * @return 파일 변경 내역 응답 목록
     */
    public List<GitLabFileChangeResponse> diff(Long userId, Long workspaceId, String sha) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toFileChangeResponses(client.diff(context.accessToken(), context.projectId(), sha));
    }

    /**
     * 특정 커밋 해시(SHA)와 연결된 MR (Merge Request) 목록을 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param sha         커밋 해시 (SHA)
     * @return 관련 MR 목록 응답
     */
    public List<GitLabMergeRequestResponse> mergeRequests(Long userId, Long workspaceId, String sha) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        return mapper.toMergeRequestResponses(client.mergeRequests(context.accessToken(), context.projectId(), sha));
    }

    /**
     * 특정 커밋 해시(SHA)의 CI/CD 파이프라인 빌드 상태 목록을 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param sha         커밋 해시 (SHA)
     * @param query       상태 조회 조건 쿼리
     * @return 페이징 처리된 커밋 상태 응답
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
     * 레포지토리의 브랜치 목록을 검색 조건에 맞게 페이징 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param query       브랜치 조회 조건 쿼리
     * @return 페이징 처리된 브랜치 목록 응답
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
     * 레포지토리의 보호 브랜치(Protected Branch) 목록을 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param search      검색어 (브랜치명)
     * @return 보호 브랜치 목록 응답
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
