package com.sixmen.backend.integration.gitlab.webhook.mattermost;

import com.sixmen.backend.integration.gitlab.webhook.event.GitLabMergeRequestOpenedEvent;
import com.sixmen.backend.integration.mattermost.team.service.MattermostTeamChannelService;
import com.sixmen.backend.integration.mattermost.webhook.incoming.MattermostIncomingWebhookClient;
import com.sixmen.backend.integration.mattermost.webhook.incoming.dto.MattermostMessagePayload;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceStatus;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * GitLab MR open 웹훅을 워크스페이스가 {@code /on}으로 지정한 Mattermost 채널에 게시한다.
 *
 * <p>{@code NoticePostedSseDispatchListener}와 달리 우리 DB에 아무것도 쓰지 않아(웹훅 payload만으로
 * 메시지가 완성됨) 기다릴 트랜잭션이 없으므로 {@code @TransactionalEventListener(AFTER_COMMIT)}
 * 대신 plain {@code @EventListener}를 쓴다(flows/gitlab-mr-mattermost-notification.md §4).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GitLabMergeRequestMattermostNotifier {

    private final WorkspaceRepository workspaceRepository;
    private final MattermostTeamChannelService teamChannelService;
    private final MattermostIncomingWebhookClient incomingWebhookClient;

    @Async
    @EventListener
    public void onMergeRequestOpened(GitLabMergeRequestOpenedEvent event) {
        Workspace workspace = workspaceRepository.findById(event.workspaceId()).orElse(null);
        if (workspace == null || workspace.getStatus() != WorkspaceStatus.ACTIVE) {
            return;
        }
        // 아무도 /on을 실행하지 않은 워크스페이스는 조용히 스킵한다 — 옵트인이라 정상 상태다.
        String channelName = workspace.getMattermostChannelName();
        if (channelName == null || channelName.isBlank()) {
            return;
        }
        Optional<String> webhookId = teamChannelService.decryptedGlobalIncomingWebhookId();
        if (webhookId.isEmpty()) {
            log.error("GitLab MR Mattermost 알림 발송 스킵: 전체공지 채널의 incoming webhook이 설정되어 있지 않습니다. workspaceId={}",
                    event.workspaceId());
            return;
        }
        String text = GitLabMergeRequestMattermostMessageFormatter.format(event.payload());
        dispatch(webhookId.get(), channelName, text);
    }

    // Why: 재시도는 1회로 끝낸다. 이 리스너는 @Async라 여기서 예외를 올려봐야 웹훅 응답에
    // 영향을 주지 않지만, 무한 재시도는 Mattermost 장애 시 스레드 풀만 잡아먹는다.
    private void dispatch(String webhookId, String channelName, String text) {
        try {
            send(webhookId, channelName, text);
        } catch (RuntimeException firstFailure) {
            log.error("GitLab MR Mattermost 알림 발송 실패, 1회 재시도합니다: channelName={}", channelName, firstFailure);
            retry(webhookId, channelName, text);
        }
    }

    private void retry(String webhookId, String channelName, String text) {
        try {
            send(webhookId, channelName, text);
        } catch (RuntimeException retryFailure) {
            log.error("GitLab MR Mattermost 알림 발송 재시도도 실패했습니다: channelName={}", channelName, retryFailure);
        }
    }

    private void send(String webhookId, String channelName, String text) {
        incomingWebhookClient.send(webhookId, new MattermostMessagePayload(text, channelName));
    }
}
