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
