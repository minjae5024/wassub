package com.sixmen.backend.integration.notion.controller;

import com.sixmen.backend.integration.notion.client.NotionBotUser;
import java.util.Objects;

/** Notion 연결 진단에서 공개 가능한 bot과 workspace 정보만 반환한다. */
public record NotionConnectionDiagnosisResponse(
        String botId,
        String botName,
        String botAvatarUrl,
        String workspaceId,
        String workspaceName
) {

    /** provider 모델에서 token과 내부 불변식 필드를 제외한 다섯 필드만 선택한다. */
    public static NotionConnectionDiagnosisResponse from(NotionBotUser botUser) {
        Objects.requireNonNull(botUser, "botUser는 필수입니다.");
        return new NotionConnectionDiagnosisResponse(
                botUser.id(),
                botUser.name(),
                botUser.avatarUrl(),
                botUser.workspaceId(),
                botUser.workspaceName()
        );
    }
}
