package com.sixmen.backend.integration.gitlab.webhook;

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
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.integration.gitlab.webhook.public-base-url:}")
    private String publicBaseUrl;

    @Transactional
    public GitLabWebhookSetupResponse issue(Long userId, Long workspaceId) {
        contextService.resolveOwner(userId, workspaceId);
        WorkspaceToolConnection connection = connectionRepository
                .findByWorkspaceIdAndProvider(workspaceId, ToolProvider.GITLAB)
                .orElseThrow(() -> new GitLabDashboardAccessException(
                        GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED));
        String callbackUrl = callbackUrl();
        String secret = newSecret();
        connection.configureGitLabWebhook(null, callbackUrl, cipher.encrypt(secret));
        return new GitLabWebhookSetupResponse(callbackUrl, secret);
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
