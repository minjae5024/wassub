package com.sixmen.backend.integration.mattermost.slashcommand;

import com.sixmen.backend.integration.mattermost.slashcommand.dto.MattermostSlashCommandRequest;
import com.sixmen.backend.integration.mattermost.slashcommand.dto.MattermostSlashCommandResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/mattermost/slash-command")
public class MattermostSlashCommandController {

    private final MattermostSlashCommandService slashCommandService;

    public MattermostSlashCommandController(MattermostSlashCommandService slashCommandService) {
        this.slashCommandService = slashCommandService;
    }

    @PostMapping
    public ResponseEntity<MattermostSlashCommandResponse> handleCommand(
            @RequestParam("token") String token,
            @RequestParam(value = "team_id", required = false) String teamId,
            @RequestParam(value = "team_domain", required = false) String teamDomain,
            @RequestParam(value = "channel_id", required = false) String channelId,
            @RequestParam(value = "channel_name", required = false) String channelName,
            @RequestParam(value = "user_id", required = false) String userId,
            @RequestParam(value = "user_name", required = false) String userName,
            @RequestParam(value = "command", required = false) String command,
            @RequestParam(value = "text", required = false) String text
    ) {
        if (!slashCommandService.isValidToken(token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        MattermostSlashCommandResponse response = slashCommandService.handleCommand(new MattermostSlashCommandRequest(
                token, teamId, teamDomain, channelId, channelName, userId, userName, command, text
        ));

        return ResponseEntity.ok(response);
    }
}
