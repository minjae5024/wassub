package com.sixmen.backend.integration.notion.client;

import java.util.Objects;

/** Notion token 응답에서 연결 저장과 후속 API 호출에 필요한 내부 결과만 보관한다. */
public record NotionTokenExchangeResult(
        String accessToken,
        String tokenType,
        String refreshToken,
        String botId,
        String workspaceId,
        String workspaceName,
        String workspaceIcon,
        NotionOwnerInfo owner,
        String duplicatedTemplateId
) {

    private static final String SUPPORTED_TOKEN_TYPE = "bearer";

    /**
     * 필수 연결 정보와 Notion의 bearer 인증 계약을 생성 시점에 검증한다.
     * 선택 문자열은 null을 허용하지만 값이 존재한다면 공백만 있는 값은 잘못된 응답으로 거부한다.
     */
    public NotionTokenExchangeResult {
        accessToken = requireNonBlank(accessToken, "accessToken");
        tokenType = requireNonBlank(tokenType, "tokenType");
        if (!SUPPORTED_TOKEN_TYPE.equals(tokenType)) {
            throw new IllegalArgumentException("tokenType은 bearer여야 합니다.");
        }
        refreshToken = requireNonBlankWhenPresent(refreshToken, "refreshToken");
        botId = requireNonBlank(botId, "botId");
        workspaceId = requireNonBlank(workspaceId, "workspaceId");
        workspaceName = requireNonBlankWhenPresent(workspaceName, "workspaceName");
        workspaceIcon = requireNonBlankWhenPresent(workspaceIcon, "workspaceIcon");
        owner = Objects.requireNonNull(owner, "owner");
        duplicatedTemplateId = requireNonBlankWhenPresent(duplicatedTemplateId, "duplicatedTemplateId");
    }

    /** refresh token이 응답에 포함되어 향후 token 재발급을 지원할 수 있는지 반환한다. */
    public boolean supportsRefresh() {
        return refreshToken != null;
    }

    /**
     * 로깅이나 디버깅 과정에서 token 원문이 노출되지 않도록 두 token 필드를 항상 마스킹한다.
     * record의 기본 toString을 사용하면 모든 구성요소가 그대로 출력되므로 반드시 이 구현을 유지해야 한다.
     */
    @Override
    public String toString() {
        return "NotionTokenExchangeResult[accessToken=***, tokenType=" + tokenType
                + ", refreshToken=***, botId=" + botId
                + ", workspaceId=" + workspaceId
                + ", workspaceName=" + workspaceName
                + ", workspaceIcon=" + workspaceIcon
                + ", owner=" + owner
                + ", duplicatedTemplateId=" + duplicatedTemplateId + "]";
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }

    private static String requireNonBlankWhenPresent(String value, String fieldName) {
        if (value != null && value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 값이 존재하면 공백일 수 없습니다.");
        }
        return value;
    }
}
