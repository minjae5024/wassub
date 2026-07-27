package com.sixmen.backend.integration.notion.client;

/** Notion resource API 호출을 서비스 계층과 분리하는 provider Client 경계다. */
public interface NotionApiClient {

    /** 현재 access token에 연결된 Notion bot 정보를 조회한다. */
    NotionBotUser retrieveCurrentBot(String accessToken);
}
