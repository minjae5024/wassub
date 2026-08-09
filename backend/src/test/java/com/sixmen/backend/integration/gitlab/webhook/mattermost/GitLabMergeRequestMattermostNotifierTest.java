package com.sixmen.backend.integration.gitlab.webhook.mattermost;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookPayload;
import com.sixmen.backend.integration.gitlab.webhook.event.GitLabMergeRequestOpenedEvent;
import com.sixmen.backend.integration.mattermost.team.service.MattermostTeamChannelService;
import com.sixmen.backend.integration.mattermost.webhook.incoming.MattermostIncomingWebhookClient;
import com.sixmen.backend.integration.mattermost.webhook.incoming.dto.MattermostMessagePayload;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClientException;

@ExtendWith(MockitoExtension.class)
class GitLabMergeRequestMattermostNotifierTest {

    @Mock private WorkspaceRepository workspaceRepository;
    @Mock private MattermostTeamChannelService teamChannelService;
    @Mock private MattermostIncomingWebhookClient incomingWebhookClient;
    @InjectMocks private GitLabMergeRequestMattermostNotifier notifier;

    @Test
    void onMergeRequestOpened_sendsToBoundChannel() {
        when(workspaceRepository.findById(5L)).thenReturn(Optional.of(boundWorkspace("team-channel")));
        when(teamChannelService.decryptedGlobalIncomingWebhookId()).thenReturn(Optional.of("webhook-id"));

        notifier.onMergeRequestOpened(new GitLabMergeRequestOpenedEvent(5L, payload()));

        verify(incomingWebhookClient).send("webhook-id", new MattermostMessagePayload(
                GitLabMergeRequestMattermostMessageFormatter.format(payload()), "team-channel"));
    }

    @Test
    void onMergeRequestOpened_skips_whenWorkspaceNotFound() {
        when(workspaceRepository.findById(5L)).thenReturn(Optional.empty());

        notifier.onMergeRequestOpened(new GitLabMergeRequestOpenedEvent(5L, payload()));

        verify(incomingWebhookClient, never()).send(any(), any());
    }

    @Test
    void onMergeRequestOpened_skips_whenWorkspaceEnded() {
        Workspace workspace = boundWorkspace("team-channel");
        workspace.end();
        when(workspaceRepository.findById(5L)).thenReturn(Optional.of(workspace));

        notifier.onMergeRequestOpened(new GitLabMergeRequestOpenedEvent(5L, payload()));

        verify(incomingWebhookClient, never()).send(any(), any());
    }

    // /on을 아무도 실행하지 않은 워크스페이스는 옵트인 미설정이라 조용히 스킵한다.
    @Test
    void onMergeRequestOpened_skips_whenChannelNameNull() {
        when(workspaceRepository.findById(5L)).thenReturn(Optional.of(boundWorkspace(null)));

        notifier.onMergeRequestOpened(new GitLabMergeRequestOpenedEvent(5L, payload()));

        verify(incomingWebhookClient, never()).send(any(), any());
    }

    @Test
    void onMergeRequestOpened_skips_whenGlobalIncomingWebhookMissing() {
        when(workspaceRepository.findById(5L)).thenReturn(Optional.of(boundWorkspace("team-channel")));
        when(teamChannelService.decryptedGlobalIncomingWebhookId()).thenReturn(Optional.empty());

        notifier.onMergeRequestOpened(new GitLabMergeRequestOpenedEvent(5L, payload()));

        verify(incomingWebhookClient, never()).send(any(), any());
    }

    @Test
    void onMergeRequestOpened_retriesOnce_whenFirstAttemptFails() {
        when(workspaceRepository.findById(5L)).thenReturn(Optional.of(boundWorkspace("team-channel")));
        when(teamChannelService.decryptedGlobalIncomingWebhookId()).thenReturn(Optional.of("webhook-id"));
        doThrow(new RestClientException("timeout")).doNothing()
                .when(incomingWebhookClient).send(eq("webhook-id"), any());

        notifier.onMergeRequestOpened(new GitLabMergeRequestOpenedEvent(5L, payload()));

        verify(incomingWebhookClient, times(2)).send(eq("webhook-id"), any());
    }

    @Test
    void onMergeRequestOpened_swallowsFailure_whenRetryAlsoFails() {
        when(workspaceRepository.findById(5L)).thenReturn(Optional.of(boundWorkspace("team-channel")));
        when(teamChannelService.decryptedGlobalIncomingWebhookId()).thenReturn(Optional.of("webhook-id"));
        doThrow(new RestClientException("timeout"))
                .when(incomingWebhookClient).send(eq("webhook-id"), any());

        notifier.onMergeRequestOpened(new GitLabMergeRequestOpenedEvent(5L, payload()));

        verify(incomingWebhookClient, times(2)).send(eq("webhook-id"), any());
    }

    private Workspace boundWorkspace(String channelName) {
        Workspace workspace = Workspace.create("team", null);
        ReflectionTestUtils.setField(workspace, "id", 5L);
        workspace.changeMattermostChannelName(channelName);
        return workspace;
    }

    private GitLabWebhookPayload payload() {
        GitLabWebhookPayload.ObjectAttributes attrs = new GitLabWebhookPayload.ObjectAttributes(
                7L, "로그인 기능 추가", "open", "https://lab.ssafy.com/mr/7",
                null, null, null, null, null, null, null, null);
        return new GitLabWebhookPayload(
                null, new GitLabWebhookPayload.Project(502L), null, null, null, null,
                new GitLabWebhookPayload.User(1L, "홍길동"), attrs, List.of(), null);
    }
}
