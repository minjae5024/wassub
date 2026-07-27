package com.sixmen.backend.integration.notion.client;

/** Notion token 교환 실패를 HTTP 상태와 공급자 오류 code로 구조화한다. */
public record NotionTokenExchangeFailure(int httpStatus, String code) {

    /** 실제 HTTP 실패와 비어 있지 않은 공급자 code만 실패 모델로 허용한다. */
    public NotionTokenExchangeFailure {
        if (httpStatus < 400 || httpStatus > 599) {
            throw new IllegalArgumentException("httpStatus는 오류 상태 범위여야 합니다.");
        }
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("code는 비어 있을 수 없습니다.");
        }
    }
}
