package com.sixmen.backend.integration.notion.security;

/** access token과 refresh token 암호문을 서로 바꿔 쓸 수 없게 암호화 목적을 구분한다. */
public enum NotionTokenPurpose {
    ACCESS_TOKEN("access-token"),
    REFRESH_TOKEN("refresh-token");

    private final String aadValue;

    NotionTokenPurpose(String aadValue) {
        this.aadValue = aadValue;
    }

    /** enum 이름 변경과 영속 암호문 형식 변경을 분리한 AAD 값을 반환한다. */
    String aadValue() {
        return aadValue;
    }
}
