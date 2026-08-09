package com.sixmen.backend.integration.mattermost.slashcommand;

import com.sixmen.backend.integration.mattermost.pairing.MattermostPairingService;
import com.sixmen.backend.integration.mattermost.slashcommand.dto.MattermostSlashCommandRequest;
import com.sixmen.backend.integration.mattermost.slashcommand.dto.MattermostSlashCommandResponse;
import com.sixmen.backend.integration.mattermost.team.service.MattermostTeamChannelService;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code /on <페어링 코드>} 슬래시커맨드로 Mattermost 계정을 내부 User에 연결하고,
 * 명령을 입력한 채널을 그 사용자 워크스페이스의 GitLab MR 알림 채널로 지정한다.
 */
@Slf4j
@Service
public class MattermostSlashCommandService {

    private static final String RESPONSE_TYPE_EPHEMERAL = "ephemeral";
    private static final String USAGE_MESSAGE = "\"/on <페어링 코드>\" 형태로 입력해 주세요. 코드는 이슈 알림 설정 화면에서 발급받을 수 있습니다.";
    private static final String INVALID_CODE_MESSAGE = "페어링 코드가 올바르지 않거나 이미 사용되었습니다. 이슈 알림 설정 화면에서 코드를 다시 확인해 주세요.";
    private static final String CHANNEL_BOUND_MESSAGE = "이 채널로 MR 알림을 보냅니다.";
    private static final String ALREADY_PAIRED_PREFIX = "이미 연결된 계정입니다. ";
    private static final String PAIRED_PREFIX = "계정을 연결했습니다. ";

    private final MattermostTeamChannelService teamChannelService;
    private final MattermostPairingService pairingService;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final WorkspaceRepository workspaceRepository;

    public MattermostSlashCommandService(
            MattermostTeamChannelService teamChannelService,
            MattermostPairingService pairingService,
            WorkspaceMemberRepository workspaceMemberRepository,
            WorkspaceRepository workspaceRepository) {
        this.teamChannelService = teamChannelService;
        this.pairingService = pairingService;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.workspaceRepository = workspaceRepository;
    }

    public boolean isValidToken(String token) {
        return teamChannelService.isValidSlashCommandToken(token);
    }

    @Transactional
    public MattermostSlashCommandResponse handleCommand(MattermostSlashCommandRequest request) {
        log.info("Mattermost slash command handled: userId={}, userName={}, channelId={}, channelName={}, command={}",
                request.userId(), request.userName(), request.channelId(), request.channelName(), request.command());

        if (!isOnCommand(request.command())) {
            return ephemeral(USAGE_MESSAGE);
        }

        Optional<Long> linkedUserId = pairingService.findLinkedUserId(request.userId());
        if (linkedUserId.isPresent()) {
            bindWorkspaceChannel(linkedUserId.get(), request.channelName());
            return ephemeral(ALREADY_PAIRED_PREFIX + CHANNEL_BOUND_MESSAGE);
        }

        String code = request.text() == null ? "" : request.text().trim();
        if (code.isBlank()) {
            return ephemeral(USAGE_MESSAGE);
        }

        Optional<Long> pairedUserId = pairingService.pairByCode(code, request.userId(), request.userName());
        if (pairedUserId.isEmpty()) {
            return ephemeral(INVALID_CODE_MESSAGE);
        }
        bindWorkspaceChannel(pairedUserId.get(), request.channelName());
        return ephemeral(PAIRED_PREFIX + CHANNEL_BOUND_MESSAGE);
    }

    /**
     * {@code /on}을 입력할 때마다 그 채널로 워크스페이스의 MR 알림 채널을 덮어쓴다
     * (last-write-wins, flows/gitlab-mr-mattermost-notification.md §1).
     *
     * <p>Why: 잘못 걸렸거나 채널이 사라졌을 때 올바른 채널에서 {@code /on}을 다시 치는 것 자체가
     * 복구 수단이라, 별도 재바인딩 UI/API를 두지 않는다. 사용자는 실질적으로 워크스페이스 1개에만
     * 속한다는 전제(ADR-0012)로 첫 번째 소속 워크스페이스를 쓴다.
     */
    private void bindWorkspaceChannel(Long userId, String channelName) {
        if (channelName == null || channelName.isBlank()) {
            return;
        }
        List<WorkspaceMember> memberships = workspaceMemberRepository.findAllByUserId(userId);
        if (memberships.isEmpty()) {
            return;
        }
        workspaceRepository.findById(memberships.getFirst().getWorkspaceId())
                .ifPresent(workspace -> workspace.changeMattermostChannelName(channelName));
    }

    private boolean isOnCommand(String command) {
        if (command == null) {
            return false;
        }
        String action = command.startsWith("/") ? command.substring(1) : command;
        return "on".equalsIgnoreCase(action);
    }

    private MattermostSlashCommandResponse ephemeral(String text) {
        return new MattermostSlashCommandResponse(RESPONSE_TYPE_EPHEMERAL, text);
    }
}
