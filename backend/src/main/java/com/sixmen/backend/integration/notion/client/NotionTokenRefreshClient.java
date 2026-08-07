package com.sixmen.backend.integration.notion.client;

/** 저장된 refresh token을 새 Notion token으로 교환하는 provider 경계다. */
@FunctionalInterface
public interface NotionTokenRefreshClient {

    /** refresh token 평문은 구현 내부의 단일 HTTP 요청에서만 사용하고 로그나 예외에 남기지 않는다. */
    NotionTokenRefreshResult refresh(String refreshToken);
}
