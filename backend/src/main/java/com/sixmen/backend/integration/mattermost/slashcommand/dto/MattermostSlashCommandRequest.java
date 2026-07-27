package com.sixmen.backend.integration.mattermost.slashcommand.dto;

/**
 * Mattermost Slash Command가 트리거 시 전달하는 요청 페이로드.
 *
 * @see <a href="https://developers.mattermost.com/integrate/slash-commands/custom/">Mattermost Slash Commands</a>
 */
public record MattermostSlashCommandRequest(
        String token,
        String teamId,
        String teamDomain,
        String channelId,
        String channelName,
        String userId,
        String userName,
        String command,
        String text
) {
}
