package com.sixmen.backend.integration.mattermost.webhook.incoming.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** {@code channel}이 null이면 incoming webhook 생성 시 지정한 기본 채널로 발송된다. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MattermostMessagePayload(String text, String channel) {

    public MattermostMessagePayload(String text) {
        this(text, null);
    }
}
