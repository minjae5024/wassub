package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.jira.client.JiraAuthClient;
import com.sixmen.backend.integration.jira.client.dto.JiraAccessibleResource;
import com.sixmen.backend.integration.jira.client.dto.JiraTokenResponse;
import com.sixmen.backend.integration.jira.config.JiraProperties;
import com.sixmen.backend.integration.jira.entity.JiraWorkspaceConnection;
import com.sixmen.backend.integration.jira.repository.JiraWorkspaceConnectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Jira OAuth 3LO 연동. <b>팀(workspace) 단위</b>로 저장한다.
 *
 * <p>연결자는 자신이 속한 workspace(사용자 ∈ 1 workspace 전제)에 Jira 연결을 만든다. 토큰·사이트는
 * {@link JiraWorkspaceConnection}(provider 전용 테이블)에 저장돼 팀 전원이 공유한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraOAuthService {

    private static final String AUTHORIZE_PATH = "/authorize";

    private final JiraProperties properties;
    private final JiraAuthClient authClient;
    private final JiraOAuthStateStore stateStore;
    private final WorkspaceMemberRepository memberRepository;
    private final JiraWorkspaceConnectionRepository connectionRepository;
    private final OAuthTokenCipher tokenCipher;

    public String buildAuthorizeUrl(Long userId) {
        String state = stateStore.issue(userId);
        return UriComponentsBuilder.fromUriString(properties.authBaseUrl())
                .path(AUTHORIZE_PATH)
                .queryParam("audience", "api.atlassian.com")
                .queryParam("client_id", properties.clientId())
                .queryParam("scope", properties.normalizedScopes())
                .queryParam("redirect_uri", properties.redirectUri())
                .queryParam("state", state)
                .queryParam("response_type", "code")
                .queryParam("prompt", "consent")
                .build()
                .encode()
                .toUriString();
    }

    @Transactional
    public Long handleCallback(String code, String state) {
        Long userId = stateStore.consume(state);
        if (userId == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "유효하지 않은 연동 요청입니다.");
        }
        Long workspaceId = resolveWorkspaceId(userId);

        JiraTokenResponse token = authClient.exchangeCode(code);
        validateToken(token);
        JiraAccessibleResource site = resolveSite(token.accessToken());
        Instant expiresAt = Instant.now().plusSeconds(token.expiresIn());
        String accessCiphertext = tokenCipher.encrypt(token.accessToken());
        String refreshCiphertext = tokenCipher.encrypt(token.refreshToken());

        // Jira 연결은 사이트(cloudId) 단위이고 workspace당 1건이다.
        connectionRepository.findByWorkspaceId(workspaceId)
                .ifPresentOrElse(
                        connection -> {
                            connection.changeSite(site.id(), site.url());
                            connection.rotateTokens(accessCiphertext, refreshCiphertext, expiresAt);
                        },
                        () -> connectionRepository.save(JiraWorkspaceConnection.create(
                                workspaceId, site.id(), site.url(),
                                accessCiphertext, refreshCiphertext, expiresAt)));

        log.info("Jira 팀 연동 완료: workspaceId={}, cloudId={}, grantedScopes={}",
                workspaceId, site.id(), site.scopes());
        return userId;
    }

    /** 연결자가 속한 workspace. 사용자 ∈ 1 workspace 전제. */
    private Long resolveWorkspaceId(Long userId) {
        List<WorkspaceMember> members = memberRepository.findAllByUserId(userId);
        if (members.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "워크스페이스에 속해 있지 않아 Jira를 연동할 수 없습니다.");
        }
        return members.getFirst().getWorkspaceId();
    }

    private void validateToken(JiraTokenResponse token) {
        if (token == null
                || token.accessToken() == null || token.accessToken().isBlank()
                || token.refreshToken() == null || token.refreshToken().isBlank()
                || token.expiresIn() == null || token.expiresIn() <= 0) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "Jira 토큰 응답이 올바르지 않습니다.");
        }
    }

    private JiraAccessibleResource resolveSite(String accessToken) {
        List<JiraAccessibleResource> resources = authClient.accessibleResources(accessToken);
        if (resources.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "접근 가능한 Jira 사이트가 없습니다. 동의 화면에서 사이트를 선택했는지 확인해 주세요.");
        }
        if (resources.size() > 1) {
            log.warn("접근 가능한 Jira 사이트가 {}개입니다. 첫 번째 사이트를 사용합니다.", resources.size());
        }
        return resources.getFirst();
    }
}
