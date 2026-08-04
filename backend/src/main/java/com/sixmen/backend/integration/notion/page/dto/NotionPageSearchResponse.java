package com.sixmen.backend.integration.notion.page.dto;

import java.util.List;

/** Notion cursor 검색 결과와 다음 추가 조회에 사용할 cursor를 반환하는 응답 DTO. */
public record NotionPageSearchResponse(List<NotionPageResponse> pages, boolean truncated) {

    /** 호출자 간 변경 가능한 목록 공유를 막는다. */
    public NotionPageSearchResponse {
        pages = List.copyOf(pages);
    }
}
