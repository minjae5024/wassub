package com.sixmen.backend.integration.mattermost.slashcommand.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record MattermostSlashCommandResponse(
        @JsonProperty("response_type") String responseType,
        String text
) {
}
