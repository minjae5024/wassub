package com.sixmen.backend.integration.notion.client;

/** 저장된 access token을 provider에서 폐기하는 외부 경계다. */
@FunctionalInterface
public interface NotionTokenRevokeClient {

    /** token은 이 호출의 HTTP body에서만 사용하고 로그나 예외 문자열에 남기지 않는다. */
    void revoke(String accessToken);
}
