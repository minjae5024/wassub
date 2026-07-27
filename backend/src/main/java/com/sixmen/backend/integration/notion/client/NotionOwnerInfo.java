package com.sixmen.backend.integration.notion.client;

/** Notion 연결을 승인한 owner의 유형과 사용자 식별자를 보관한다. */
public record NotionOwnerInfo(String type, String userId) {

    /** owner 식별에 필요한 두 문자열의 누락을 생성 시점에 차단한다. */
    public NotionOwnerInfo {
        type = requireNonBlank(type, "type");
        userId = requireNonBlank(userId, "userId");
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }
}
