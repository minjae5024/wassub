package com.sixmen.backend.integration.gitlab.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectHook;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContext;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContextService;
import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookSetupResponse;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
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

    private static final String CALLBACK = "https://hooks.example.test/api/gitlab/webhooks";

    @Mock private WorkspaceGitLabContextService contextService;
    @Mock private WorkspaceToolConnectionRepository connectionRepository;
    @Mock private OAuthTokenCipher cipher;
    @Mock private GitLabApiClient apiClient;
    @InjectMocks private GitLabWebhookSetupService service;

    @Test
    @DisplayName("register는 훅을 만들고 hookId·callback·암호문 secret을 connection에 채운다")
    void register_storesHookIdAndEncryptedSecret() {
        WorkspaceToolConnection connection = connection();
        when(cipher.encrypt(anyString())).thenAnswer(invocation -> "encrypted:" + invocation.getArgument(0));
        ReflectionTestUtils.setField(service, "publicBaseUrl", "https://hooks.example.test/");
        when(apiClient.createProjectHook(eq("pat"), eq(502L), eq(CALLBACK), anyString()))
                .thenReturn(new GitLabProjectHook(881L, GitLabApiClient.DEFAULT_WEBHOOK_NAME, GitLabApiClient.DEFAULT_WEBHOOK_DESCRIPTION, CALLBACK, true, true, false, true));

        long hookId = service.register(connection, "pat", 502L);

        assertThat(hookId).isEqualTo(881L);
        assertThat(connection.getGitlabWebhookId()).isEqualTo(881L);
        assertThat(connection.hasGitLabWebhook()).isTrue();
        assertThat(connection.getEncryptedGitlabWebhookSecret()).startsWith("encrypted:");
    }

    @Test
    @DisplayName("훅이 이미 있으면 지우고 다시 만들어 중복 등록을 막는다")
    void issue_deletesExistingHookBeforeRecreating() {
        WorkspaceToolConnection connection = connection();
        connection.configureGitLabWebhook(881L, CALLBACK, "old-encrypted");
        givenOwnerAndConnection(connection);
        when(apiClient.createProjectHook(eq("pat"), eq(502L), eq(CALLBACK), anyString()))
                .thenReturn(new GitLabProjectHook(902L, GitLabApiClient.DEFAULT_WEBHOOK_NAME, GitLabApiClient.DEFAULT_WEBHOOK_DESCRIPTION, CALLBACK, true, true, false, true));

        GitLabWebhookSetupResponse result = service.issue(7L, 41L);

        verify(apiClient).deleteProjectHook("pat", 502L, 881L);
        assertThat(result.hookId()).isEqualTo(902L);
        assertThat(result.callbackUrl()).isEqualTo(CALLBACK);
        assertThat(connection.getGitlabWebhookId()).isEqualTo(902L);
        assertThat(connection.getEncryptedGitlabWebhookSecret()).isNotEqualTo("old-encrypted");
    }

    @Test
    @DisplayName("훅이 없던 워크스페이스는 삭제를 시도하지 않는다")
    void issue_skipsDeleteWhenNoHookRecorded() {
        WorkspaceToolConnection connection = connection();
        givenOwnerAndConnection(connection);
        when(apiClient.createProjectHook(eq("pat"), eq(502L), eq(CALLBACK), anyString()))
                .thenReturn(new GitLabProjectHook(903L, GitLabApiClient.DEFAULT_WEBHOOK_NAME, GitLabApiClient.DEFAULT_WEBHOOK_DESCRIPTION, CALLBACK, true, true, false, true));

        assertThat(service.issue(7L, 41L).hookId()).isEqualTo(903L);
        verify(apiClient, never()).deleteProjectHook(anyString(), anyLong(), anyLong());
    }

    private void givenOwnerAndConnection(WorkspaceToolConnection connection) {
        when(contextService.resolveOwner(7L, 41L)).thenReturn(new WorkspaceGitLabContext(502L, "pat"));
        when(connectionRepository.findByWorkspaceIdAndProvider(41L, ToolProvider.GITLAB))
                .thenReturn(Optional.of(connection));
        when(cipher.encrypt(anyString())).thenAnswer(invocation -> "encrypted:" + invocation.getArgument(0));
        ReflectionTestUtils.setField(service, "publicBaseUrl", "https://hooks.example.test");
    }

    private WorkspaceToolConnection connection() {
        Workspace workspace = Workspace.create("webhook-team");
        ReflectionTestUtils.setField(workspace, "id", 41L);
        return WorkspaceToolConnection.gitLab(workspace, "lab.ssafy.com", 502L, "44", "team", "project",
                1L, "encrypted-pat", Instant.now().plusSeconds(3600));
    }
}
