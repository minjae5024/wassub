package com.sixmen.backend.integration.notion.client;

/** Notion users/me 응답 중 연결 진단에 필요한 bot과 workspace 정보만 보관한다. */
public record NotionBotUser(
        String id,
        String object,
        String type,
        String name,
        String avatarUrl,
        String workspaceId,
        String workspaceName
) {

    /** provider 응답이 현재 integration의 bot user임을 생성 시점에 확인한다. */
    public NotionBotUser {
        id = requireNonBlank(id, "id");
        if (!"user".equals(object)) {
            throw new IllegalArgumentException("object는 user여야 합니다.");
        }
        if (!"bot".equals(type)) {
            throw new IllegalArgumentException("type은 bot이어야 합니다.");
        }
        name = requireNonBlankWhenPresent(name, "name");
        avatarUrl = requireNonBlankWhenPresent(avatarUrl, "avatarUrl");
        workspaceId = requireNonBlankWhenPresent(workspaceId, "workspaceId");
        workspaceName = requireNonBlankWhenPresent(workspaceName, "workspaceName");
    }

    /** null이거나 공백인 필수 provider 필드를 거부한다. */
    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }

    /** nullable provider 필드는 null을 보존하되 값이 있으면 공백만 있는 값은 거부한다. */
    private static String requireNonBlankWhenPresent(String value, String fieldName) {
        if (value != null && value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 값이 존재하면 공백일 수 없습니다.");
        }
        return value;
    }
}
