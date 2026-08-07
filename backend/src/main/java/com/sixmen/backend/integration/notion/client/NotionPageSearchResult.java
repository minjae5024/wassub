package com.sixmen.backend.integration.notion.client;

import java.util.List;

/** Notion Search API의 페이지 목록과 다음 조회에 그대로 전달할 provider cursor를 함께 보존한다. */
public record NotionPageSearchResult(List<NotionPageSummary> pages, String nextCursor) {
    /** 호출자가 변경 가능한 목록을 공유하지 않도록 검색 결과 페이지 목록을 불변 복사한다. */
    public NotionPageSearchResult {
        pages = List.copyOf(pages);
    }
}
