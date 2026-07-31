package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectAccessToken;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenResponse;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenRotateResponse;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 워크스페이스에 연동된 GitLab Project Access Token (PAT)의 상태 조회 및 재발급(Rotate) 서비스.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabAccessTokenService {

    public static final int TOKEN_VALIDITY_DAYS = 21;

    private final GitLabApiClient apiClient;
    private final OAuthTokenCipher cipher;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceToolConnectionRepository connectionRepository;

    /**
     * 현재 워크스페이스에 저장된 GitLab PAT의 만료 상태 및 활성화 여부를 조회한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @return PAT 상태 정보 (토큰 ID, 만료일시, 활성화 여부)
     */
    public GitLabAccessTokenResponse getStatus(Long userId, Long workspaceId) {
        workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.WORKSPACE_NOT_FOUND));

        if (!memberRepository.existsByWorkspaceIdAndUserId(workspaceId, userId)) {
            throw new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.NOT_MEMBER);
        }

        WorkspaceToolConnection connection = connectionRepository
                .findByWorkspaceIdAndProvider(workspaceId, ToolProvider.GITLAB)
                .orElseThrow(() -> new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED));

        if (connection.getAccessTokenId() == null || connection.getEncryptedAccessToken() == null) {
            throw new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED);
        }

        boolean active = !connection.isAccessTokenExpired(Instant.now());
        return new GitLabAccessTokenResponse(
                connection.getAccessTokenId(),
                connection.getAccessTokenExpiresAt(),
                active
        );
    }

    /**
     * GitLab Project Access Token (PAT)을 21일 유효기간으로 재발급(Rotate)하고 DB에 업데이트한다.
     * <p>워크스페이스의 OWNER 권한을 가진 사용자만 실행 가능하다.
     *
     * @param userId      요청 사용자 ID (OWNER 권한 필수)
     * @param workspaceId 대상 워크스페이스 ID
     * @return 새 PAT 정보 (토큰 ID, 만료일시, 활성화 여부)
     */
    @Transactional
    public GitLabAccessTokenRotateResponse rotate(Long userId, Long workspaceId) {
        workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.WORKSPACE_NOT_FOUND));

        WorkspaceMember member = memberRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .orElseThrow(() -> new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.NOT_MEMBER));

        if (member.getRole() != WorkspaceRole.OWNER) {
            throw new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.NOT_OWNER);
        }

        WorkspaceToolConnection connection = connectionRepository
                .findByWorkspaceIdAndProvider(workspaceId, ToolProvider.GITLAB)
                .orElseThrow(() -> new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED));

        if (connection.getEncryptedAccessToken() == null) {
            throw new GitLabDashboardAccessException(GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED);
        }

        String currentPat = cipher.decrypt(connection.getEncryptedAccessToken());
        long projectId = Long.parseLong(connection.getExternalProjectId());
        LocalDate newExpiresAt = LocalDate.now(ZoneOffset.UTC).plusDays(TOKEN_VALIDITY_DAYS);

        GitLabProjectAccessToken rotated = apiClient.rotateProjectAccessToken(currentPat, projectId, newExpiresAt);

        String encryptedNewToken = cipher.encrypt(rotated.token());
        Instant rotatedExpiresAt = rotated.expiresAt().atStartOfDay(ZoneOffset.UTC).toInstant();

        connection.rotateAccessToken(rotated.id(), encryptedNewToken, rotatedExpiresAt);
        connectionRepository.save(connection);

        return new GitLabAccessTokenRotateResponse(rotated.id(), rotatedExpiresAt, true);
    }
}
