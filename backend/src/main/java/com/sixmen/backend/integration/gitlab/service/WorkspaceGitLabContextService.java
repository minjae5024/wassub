package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkspaceGitLabContextService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceToolConnectionRepository connectionRepository;
    private final OAuthTokenCipher cipher;

    /**
     * Resolves the workspace membership, GitLab project id, and workspace project access token for dashboard reads.
     */
    public WorkspaceGitLabContext resolve(Long userId, Long workspaceId) {
        workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.WORKSPACE_NOT_FOUND));
        if (!memberRepository.existsByWorkspaceIdAndUserId(workspaceId, userId)) {
            throw new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.NOT_MEMBER);
        }
        return resolveConnectedWorkspace(workspaceId);
    }

    /** Resolves a GitLab context only for the workspace OWNER. */
    public WorkspaceGitLabContext resolveOwner(Long userId, Long workspaceId) {
        workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.WORKSPACE_NOT_FOUND));
        if (memberRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .map(member -> member.getRole() == WorkspaceRole.OWNER)
                .orElse(false)) {
            return resolveConnectedWorkspace(workspaceId);
        }
        throw new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.NOT_OWNER);
    }

    private WorkspaceGitLabContext resolveConnectedWorkspace(Long workspaceId) {
        WorkspaceToolConnection connection = connectionRepository
                .findByWorkspaceIdAndProvider(workspaceId, ToolProvider.GITLAB)
                .orElseThrow(() -> new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED));
        // Why: 대시보드는 사용자 OAuth 토큰이 아니라 워크스페이스 PAT를 쓴다(ADR-0007).
        // 사용자별 재인증 없이 워크스페이스 구성원 전원이 같은 프로젝트를 조회할 수 있다.
        if (connection.getEncryptedAccessToken() == null) {
            throw new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED);
        }
        if (connection.isAccessTokenExpired(Instant.now())) {
            throw new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.ACCESS_TOKEN_EXPIRED);
        }
        try {
            return new WorkspaceGitLabContext(
                    Long.parseLong(connection.getExternalProjectId()),
                    cipher.decrypt(connection.getEncryptedAccessToken())
            );
        } catch (RuntimeException exception) {
            log.warn("GitLab dashboard token unavailable: workspaceId={}", workspaceId, exception);
            throw new GitLabDashboardAccessException(
                    GitLabDashboardAccessException.Reason.REAUTH_REQUIRED,
                    exception
            );
        }
    }
}
