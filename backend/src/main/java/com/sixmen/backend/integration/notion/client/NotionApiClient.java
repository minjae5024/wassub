package com.sixmen.backend.integration.notion.client;

/** Notion resource API 호출을 서비스 계층과 분리하는 provider Client 경계다. */
public interface NotionApiClient {

    /** 현재 access token에 연결된 Notion bot 정보를 조회한다. */
    NotionBotUser retrieveCurrentBot(String accessToken);

    /** Notion Search API로 접근 가능한 Page를 검색하고 provider cursor를 함께 반환한다. */
    NotionPageSearchResult searchPages(String accessToken, String query, String startCursor, int pageSize);

    /** Notion Page ID로 페이지의 등록·표시에 필요한 원본 표시 정보를 조회한다. */
    NotionPageSummary retrievePage(String accessToken, String pageId);
}
