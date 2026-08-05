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

/**
 * 대시보드 API 호출 시 사용자의 워크스페이스 권한을 검증하고, 연동된 GitLab 프로젝트 ID 및 복호화된 PAT 컨텍스트를 제공하는 서비스.
 */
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
     * 워크스페이스 멤버 권한을 검증하고 GitLab 프로젝트 ID 및 복호화된 Project Access Token 컨텍스트를 제공한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @return 복호화된 PAT 및 GitLab 프로젝트 ID 컨텍스트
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

    /**
     * 워크스페이스 OWNER(소유자) 권한만 검증하여 GitLab 컨텍스트를 제공한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @return 복호화된 PAT 및 GitLab 프로젝트 ID 컨텍스트
     */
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

    /**
     * 내부 시스템(FastAPI AI 리뷰 worker) 전용. 사용자 권한 검사 없이 워크스페이스 PAT만 해석한다.
     *
     * <p>{@link #resolve}·{@link #resolveOwner}와 달리 {@code userId}를 받지 않는다 — 호출자가
     * 사람이 아니라 AI 리뷰 worker라 넘길 사용자가 없다. 대신 <b>호출 경로 자체가
     * {@code X-Internal-Api-Key}로 보호</b>된다({@code InternalApiKeyFilter}).
     *
     * @param workspaceId 작업에 저장된 워크스페이스 ID
     * @return 복호화된 PAT 및 GitLab 프로젝트 ID 컨텍스트
     */
    public WorkspaceGitLabContext resolveForInternalJob(Long workspaceId) {
        return resolveConnectedWorkspace(workspaceId);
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
