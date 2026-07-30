package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.client.JiraAuthClient;
import com.sixmen.backend.integration.jira.client.dto.JiraTokenResponse;
import com.sixmen.backend.integration.jira.entity.JiraWorkspaceConnection;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import com.sixmen.backend.integration.jira.exception.JiraNotConnectedException;
import com.sixmen.backend.integration.jira.repository.JiraWorkspaceConnectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 요청 사용자를 그가 속한 workspace의 Jira 연결로 해석한다.
 *
 * <p>Jira 연동은 이제 개인이 아니라 <b>팀(workspace) 단위</b>다. 사용자 ∈ 1 workspace 전제에서
 * {@code userId → workspace → JiraWorkspaceConnection}으로 팀 공유 토큰을 얻는다. 위젯 서비스는
 * 여전히 {@code userId}만 넘기고 여기서 workspace를 해석하므로 컨트롤러·응답은 바뀌지 않는다.
 *
 * <p><b>회전식 refresh token</b>이라 갱신은 반드시 행 잠금 후 이중 확인으로 한다(팀 공유라 동시
 * 갱신이 잦고, 중복 갱신하면 연동이 조용히 끊긴다).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraWorkspaceConnectionService {

    private static final Duration EXPIRY_LEEWAY = Duration.ofMinutes(2);

    private final WorkspaceMemberRepository memberRepository;
    private final JiraWorkspaceConnectionRepository connectionRepository;
    private final JiraAuthClient authClient;
    private final OAuthTokenCipher tokenCipher;

    /** 사용자가 속한 workspace id. 사용자 ∈ 1 workspace 전제. 없으면 미연동으로 본다. */
    public Long resolveWorkspaceId(Long userId) {
        List<WorkspaceMember> members = memberRepository.findAllByUserId(userId);
        if (members.isEmpty()) {
            throw new JiraNotConnectedException();
        }
        return members.getFirst().getWorkspaceId();
    }

    @Transactional
    public JiraAccessContext accessContext(Long userId) {
        return accessContextForWorkspace(resolveWorkspaceId(userId));
    }

    /**
     * workspace를 직접 아는 경우(웹훅 스케줄러 등 userId가 없는 경로)의 토큰 컨텍스트.
     */
    @Transactional
    public JiraAccessContext accessContextForWorkspace(Long workspaceId) {
        JiraWorkspaceConnection connection = requireConnection(workspaceId);
        if (isExpiring(connection)) {
            connection = requireConnectionForUpdate(workspaceId);
            if (isExpiring(connection)) {
                refresh(connection, workspaceId);
            }
        }
        return toContext(connection);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public JiraAccessContext forceRefresh(Long userId) {
        Long workspaceId = resolveWorkspaceId(userId);
        JiraWorkspaceConnection connection = requireConnectionForUpdate(workspaceId);
        refresh(connection, workspaceId);
        return toContext(connection);
    }

    private boolean isExpiring(JiraWorkspaceConnection connection) {
        Instant expiresAt = connection.getAccessTokenExpiresAt();
        return expiresAt == null || !Instant.now().plus(EXPIRY_LEEWAY).isBefore(expiresAt);
    }

    private void refresh(JiraWorkspaceConnection connection, Long workspaceId) {
        String refreshToken = tokenCipher.decrypt(connection.getEncryptedRefreshToken());
        if (refreshToken == null || refreshToken.isBlank()) {
            log.warn("Jira refresh token이 없어 갱신할 수 없습니다. workspaceId={}", workspaceId);
            throw JiraApiException.unauthorized();
        }

        JiraTokenResponse token = authClient.refresh(refreshToken);
        if (token == null
                || token.accessToken() == null || token.accessToken().isBlank()
                || token.expiresIn() == null || token.expiresIn() <= 0) {
            throw new JiraApiException(HttpStatus.BAD_GATEWAY, "Jira 토큰 응답이 올바르지 않습니다.");
        }

        String encryptedRefresh = token.refreshToken() == null || token.refreshToken().isBlank()
                ? null
                : tokenCipher.encrypt(token.refreshToken());
        connection.rotateTokens(
                tokenCipher.encrypt(token.accessToken()),
                encryptedRefresh,
                Instant.now().plusSeconds(token.expiresIn()));
        log.info("Jira 팀 토큰 갱신 완료: workspaceId={}", workspaceId);
    }

    private JiraWorkspaceConnection requireConnection(Long workspaceId) {
        return connectionRepository.findByWorkspaceId(workspaceId)
                .orElseThrow(JiraNotConnectedException::new);
    }

    private JiraWorkspaceConnection requireConnectionForUpdate(Long workspaceId) {
        return connectionRepository.findByWorkspaceIdForUpdate(workspaceId)
                .orElseThrow(JiraNotConnectedException::new);
    }

    private JiraAccessContext toContext(JiraWorkspaceConnection connection) {
        return new JiraAccessContext(
                tokenCipher.decrypt(connection.getEncryptedAccessToken()),
                connection.getCloudId(),
                connection.getSiteUrl());
    }
}
