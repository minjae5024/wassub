package com.sixmen.backend.integration.gitlab.webhook;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectHook;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContextService;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookSetupResponse;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.security.SecureRandom;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GitLabWebhookSetupService {

    private final WorkspaceGitLabContextService contextService;
    private final WorkspaceToolConnectionRepository connectionRepository;
    private final OAuthTokenCipher cipher;
    private final GitLabApiClient apiClient;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.integration.gitlab.webhook.public-base-url:}")
    private String publicBaseUrl;

    @Transactional
    public GitLabWebhookSetupResponse issue(Long userId, Long workspaceId) {
        var context = contextService.resolveOwner(userId, workspaceId);
        WorkspaceToolConnection connection = connectionRepository
                .findByWorkspaceIdAndProvider(workspaceId, ToolProvider.GITLAB)
                .orElseThrow(() -> new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED));
        // Why: 지우지 않고 또 만들면 같은 URL의 훅이 중복돼 MR 하나에 SSE가 2번 온다.
        // deleteProjectHook은 404를 이미 삼키므로 존재 확인이 따로 필요 없다.
        if (connection.getGitlabWebhookId() != null) {
            apiClient.deleteProjectHook(context.accessToken(), context.projectId(), connection.getGitlabWebhookId());
        }
        return new GitLabWebhookSetupResponse(callbackUrl(), register(connection, context.accessToken(),
                context.projectId()));
    }

    /**
     * 훅을 새로 등록하고 connection에 hookId·callback·암호화된 secret을 채운다. 저장은 호출자가 한다.
     *
     * <p>secret은 사용자에게 노출하지 않는다 — GitLab에 직접 심으므로 사람이 옮겨 적을 일이 없다.
     */
    public long register(WorkspaceToolConnection connection, String pat, long projectId) {
        String callbackUrl = callbackUrl();
        String secret = newSecret();
        GitLabProjectHook hook = apiClient.createProjectHook(pat, projectId, callbackUrl, secret);
        connection.configureGitLabWebhook(hook.id(), callbackUrl, cipher.encrypt(secret));
        return hook.id();
    }

    private String callbackUrl() {
        if (publicBaseUrl == null || publicBaseUrl.isBlank()) {
            throw new IllegalStateException("GitLab webhook public base URL is not configured.");
        }
        return publicBaseUrl.replaceFirst("/+$", "") + "/api/gitlab/webhooks";
    }

    private String newSecret() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
