package com.sixmen.backend.integration.notion.client;

/** Notion refresh 응답에서 token 저장 갱신에 필요한 내부 값만 보관한다. */
public record NotionTokenRefreshResult(
        String accessToken,
        String tokenType,
        String refreshToken
) {

    private static final String SUPPORTED_TOKEN_TYPE = "bearer";

    /** 필수 access token과 bearer 계약을 검증하고 nullable refresh token의 공백 값은 거부한다. */
    public NotionTokenRefreshResult {
        accessToken = requireNonBlank(accessToken, "accessToken");
        tokenType = requireNonBlank(tokenType, "tokenType");
        if (!SUPPORTED_TOKEN_TYPE.equals(tokenType)) {
            throw new IllegalArgumentException("tokenType은 bearer여야 합니다.");
        }
        refreshToken = requireNonBlankWhenPresent(refreshToken, "refreshToken");
    }

    /** 새 refresh token이 있어 기존 암호문을 교체해야 하는지 반환한다. */
    public boolean hasRotatedRefreshToken() {
        return refreshToken != null;
    }

    /** record 기본 문자열 표현을 막아 두 token이 로그나 디버거에 노출되지 않게 한다. */
    @Override
    public String toString() {
        return "NotionTokenRefreshResult[accessToken=***, tokenType=" + tokenType + ", refreshToken=***]";
    }

    /** 필수 provider 응답의 누락을 필드명만 포함한 예외로 거부한다. */
    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }

    /** nullable 응답은 허용하지만 존재하는 값을 공백 token으로 취급하지 않는다. */
    private static String requireNonBlankWhenPresent(String value, String fieldName) {
        if (value != null && value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 값이 존재하면 공백일 수 없습니다.");
        }
        return value;
    }
}
