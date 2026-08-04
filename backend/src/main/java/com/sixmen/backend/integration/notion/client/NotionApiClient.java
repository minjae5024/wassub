package com.sixmen.backend.integration.notion.client;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;

/** Notion resource API 호출을 서비스 계층과 분리하는 provider Client 경계다. */
public interface NotionApiClient {

    /** 현재 access token에 연결된 Notion bot 정보를 조회한다. */
    NotionBotUser retrieveCurrentBot(String accessToken);

    /** Notion Search API로 접근 가능한 Page를 검색하고 provider cursor를 함께 반환한다. */
    NotionPageSearchResult searchPages(String accessToken, String query, String startCursor, int pageSize);

    /** Notion Page ID로 페이지의 등록·표시에 필요한 원본 표시 정보를 조회한다. */
    NotionPageSummary retrievePage(String accessToken, String pageId);

    String retrievePageMarkdown(String accessToken, String pageId);

    /** 선택한 Page 아래에 용도별 고정 스키마 Database를 생성한다. */
    NotionDatabaseResource createDatabase(String accessToken, String parentPageId, NotionDatabasePurpose purpose);

    /** Notion Database 식별자로 URL과 생성된 Data Source 식별자를 조회한다. */
    NotionDatabaseResource retrieveDatabase(String accessToken, String databaseId);

    /** 활성 Data Source에 새 문서 Page를 생성한다. */
    NotionCreatedPage createPage(
            String accessToken,
            String dataSourceId,
            String titlePropertyName,
            String title,
            String markdown);
}
