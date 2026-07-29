package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabProjectSettingsClient;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectSettingsResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabProjectSettingsService {

    private final WorkspaceGitLabContextService contextService;
    private final GitLabProjectSettingsClient client;

    /**
     * Returns the merge request related settings of the connected GitLab project.
     *
     * <p>Why: 읽기만 제공한다. PAT로 설정을 변경하면 GitLab 감사 기록에 봇 계정의 행동으로 남으므로
     * 변경은 사용자가 GitLab 설정 화면에서 직접 하도록 딥링크로 보낸다.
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
