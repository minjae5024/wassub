package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabProjectSettingsClient;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectSettingsResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 대시보드용 GitLab 프로젝트 설정 (기본 브랜치, 머지 옵션, 파이프라인 통과 조건 등) 조회 서비스.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabProjectSettingsService {

    private final WorkspaceGitLabContextService contextService;
    private final GitLabProjectSettingsClient client;

    /**
     * 연동된 GitLab 프로젝트의 MR 관련 설정 정보를 조회한다. (읽기 전용)
     *
     * <p>PAT로 프로젝트 설정을 변경하면 GitLab 감사 로그에 봇 계정 변경으로 기록되므로 읽기만 제공한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @return 프로젝트 설정 응답
     */
    public GitLabProjectSettingsResponse settings(Long userId, Long workspaceId) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        GitLabProjectSettingsClient.GitLabProjectSettingsRecord settings =
                client.projectSettings(context.accessToken(), context.projectId());

        return new GitLabProjectSettingsResponse(
                settings.projectId(),
                settings.defaultBranch(),
                settings.webUrl(),
                settings.mergeMethod(),
                settings.squashOption(),
                settings.mergeRequestsTemplate(),
                Boolean.TRUE.equals(settings.removeSourceBranchAfterMerge()),
                Boolean.TRUE.equals(settings.onlyAllowMergeIfPipelineSucceeds()),
                Boolean.TRUE.equals(settings.onlyAllowMergeIfAllDiscussionsAreResolved())
        );
    }
}
