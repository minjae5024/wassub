package com.sixmen.backend.integration.mattermost.slashcommand;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.mattermost.pairing.MattermostPairingService;
import com.sixmen.backend.integration.mattermost.slashcommand.dto.MattermostSlashCommandRequest;
import com.sixmen.backend.integration.mattermost.slashcommand.dto.MattermostSlashCommandResponse;
import com.sixmen.backend.integration.mattermost.team.service.MattermostTeamChannelService;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MattermostSlashCommandServiceTest {

    @Mock
    private MattermostTeamChannelService teamChannelService;

    @Mock
    private MattermostPairingService pairingService;

    @Mock
    private WorkspaceMemberRepository workspaceMemberRepository;

    @Mock
    private WorkspaceRepository workspaceRepository;

    private MattermostSlashCommandService service() {
        return new MattermostSlashCommandService(
                teamChannelService, pairingService, workspaceMemberRepository, workspaceRepository);
    }

    private static MattermostSlashCommandRequest request(String command, String text) {
        return new MattermostSlashCommandRequest(
                "token", "team-id", "team-domain", "channel-id", "channel-name",
                "mm-user-1", "hjw", command, text);
    }

    private Workspace stubMembership(Long userId) {
        // WorkspaceMember의 생성자·팩토리는 패키지 밖에서 못 쓰므로(protected/private) 목으로 세운다.
        WorkspaceMember member = org.mockito.Mockito.mock(WorkspaceMember.class);
        lenient().when(member.getWorkspaceId()).thenReturn(9L);
        Workspace workspace = Workspace.create("team", null);
        lenient().when(workspaceMemberRepository.findAllByUserId(userId)).thenReturn(List.of(member));
        lenient().when(workspaceRepository.findById(9L)).thenReturn(Optional.of(workspace));
        return workspace;
    }

    @Test
    void isValidToken_delegatesToTeamChannelService() {
        when(teamChannelService.isValidSlashCommandToken("configured-token")).thenReturn(true);

        assertThat(service().isValidToken("configured-token")).isTrue();
    }

    @Test
    void handleCommand_returnsUsage_whenCommandIsNotOn() {
        MattermostSlashCommandResponse response = service().handleCommand(request("/off", null));

        assertThat(response.responseType()).isEqualTo("ephemeral");
        assertThat(response.text()).contains("/on <페어링 코드>");
    }

    @Test
    void handleCommand_returnsUsage_whenCodeIsMissing() {
        when(pairingService.findLinkedUserId("mm-user-1")).thenReturn(Optional.empty());

        MattermostSlashCommandResponse response = service().handleCommand(request("/on", null));

        assertThat(response.text()).contains("/on <페어링 코드>");
    }

    @Test
    void handleCommand_returnsInvalidCode_whenCodeDoesNotMatch() {
        when(pairingService.findLinkedUserId("mm-user-1")).thenReturn(Optional.empty());
        when(pairingService.pairByCode("bad-code", "mm-user-1", "hjw")).thenReturn(Optional.empty());

        MattermostSlashCommandResponse response = service().handleCommand(request("/on", "bad-code"));

        assertThat(response.text()).isEqualTo("페어링 코드가 올바르지 않거나 이미 사용되었습니다. 이슈 알림 설정 화면에서 코드를 다시 확인해 주세요.");
    }

    @Test
    void handleCommand_bindsChannelAndReportsPaired_whenCodeMatches() {
        when(pairingService.findLinkedUserId("mm-user-1")).thenReturn(Optional.empty());
        when(pairingService.pairByCode("good-code", "mm-user-1", "hjw")).thenReturn(Optional.of(1L));
        Workspace workspace = stubMembership(1L);

        MattermostSlashCommandResponse response = service().handleCommand(request("/on", "good-code"));

        assertThat(response.text()).isEqualTo("계정을 연결했습니다. 이 채널로 MR 알림을 보냅니다.");
        assertThat(workspace.getMattermostChannelName()).isEqualTo("channel-name");
    }

    // last-write-wins: 이미 연결된 사용자가 다른 채널에서 /on을 치면 그 채널로 덮어쓴다.
    @Test
    void handleCommand_rebindsChannel_whenAlreadyPaired() {
        when(pairingService.findLinkedUserId("mm-user-1")).thenReturn(Optional.of(1L));
        Workspace workspace = stubMembership(1L);
        workspace.changeMattermostChannelName("old-channel");

        MattermostSlashCommandResponse response = service().handleCommand(request("/on", null));

        assertThat(response.text()).isEqualTo("이미 연결된 계정입니다. 이 채널로 MR 알림을 보냅니다.");
        assertThat(workspace.getMattermostChannelName()).isEqualTo("channel-name");
    }

    @Test
    void handleCommand_doesNotFail_whenUserHasNoWorkspace() {
        when(pairingService.findLinkedUserId("mm-user-1")).thenReturn(Optional.of(1L));
        when(workspaceMemberRepository.findAllByUserId(1L)).thenReturn(List.of());

        MattermostSlashCommandResponse response = service().handleCommand(request("/on", null));

        assertThat(response.text()).isEqualTo("이미 연결된 계정입니다. 이 채널로 MR 알림을 보냅니다.");
    }
}
