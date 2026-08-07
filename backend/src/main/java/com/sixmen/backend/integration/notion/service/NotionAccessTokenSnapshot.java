package com.sixmen.backend.integration.notion.service;

/** provider 호출에 사용할 access token 평문과 401 비교용 저장 암호문을 함께 전달한다. */
public record NotionAccessTokenSnapshot(String accessToken, String accessTokenCiphertext) {

    /** 두 token 표현이 모두 존재해야 호출과 stale 401 비교를 같은 조회 시점 기준으로 수행할 수 있다. */
    public NotionAccessTokenSnapshot {
        accessToken = requireText(accessToken, "accessToken");
        accessTokenCiphertext = requireText(accessTokenCiphertext, "accessTokenCiphertext");
    }

    /** 로그와 디버거의 자동 문자열 변환에서 token 평문과 암호문을 모두 마스킹한다. */
    @Override
    public String toString() {
        return "NotionAccessTokenSnapshot[accessToken=***, accessTokenCiphertext=***]";
    }

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }
}
