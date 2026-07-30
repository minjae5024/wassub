package com.sixmen.backend.integration.gitlab.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContext;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContextService;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookSetupResponse;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class GitLabWebhookSetupServiceTest {

    @Mock private WorkspaceGitLabContextService contextService;
    @Mock private WorkspaceToolConnectionRepository connectionRepository;
    @Mock private OAuthTokenCipher cipher;
    @InjectMocks private GitLabWebhookSetupService service;

    @Test
    @DisplayName("OWNER가 secret을 발급하면 암호문만 저장하고 callback과 원문을 한 번 반환한다")
    void issue_ownerStoresCiphertextAndReturnsCallback() {
        WorkspaceToolConnection connection = connection();
        when(contextService.resolveOwner(7L, 41L)).thenReturn(new WorkspaceGitLabContext(502L, "pat"));
        when(connectionRepository.findByWorkspaceIdAndProvider(41L,
                com.sixmen.backend.user.toolaccount.domain.ToolProvider.GITLAB)).thenReturn(Optional.of(connection));
        when(cipher.encrypt(anyString())).thenAnswer(invocation -> "encrypted:" + invocation.getArgument(0));
        ReflectionTestUtils.setField(service, "publicBaseUrl", "https://hooks.example.test/");

        GitLabWebhookSetupResponse result = service.issue(7L, 41L);

        assertThat(result.callbackUrl()).isEqualTo("https://hooks.example.test/api/gitlab/webhooks");
        assertThat(result.secret()).matches("[A-Za-z0-9_-]{43}");
        assertThat(connection.getEncryptedGitlabWebhookSecret()).isEqualTo("encrypted:" + result.secret());
        assertThat(connection.hasGitLabWebhook()).isTrue();
    }

    private WorkspaceToolConnection connection() {
        Workspace workspace = Workspace.create("webhook-team");
        ReflectionTestUtils.setField(workspace, "id", 41L);
        return WorkspaceToolConnection.gitLab(workspace, "lab.ssafy.com", 502L, "44", "team", "project",
                1L, "encrypted-pat", Instant.now().plusSeconds(3600));
    }
}
