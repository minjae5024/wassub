package com.sixmen.backend.integration.notion.client;

/** Notion authorization code를 내부 token 교환 결과로 변환하는 외부 연동 경계다. */
@FunctionalInterface
public interface NotionTokenClient {

    /**
     * callback으로 받은 일회용 authorization code를 교환한다.
     * 구현체가 생기더라도 HTTP 세부사항과 공급자 응답 DTO는 이 경계 밖으로 노출하지 않는다.
     */
    NotionTokenExchangeResult exchangeAuthorizationCode(String authorizationCode);
}
