package com.sixmen.backend.integration.notion.service;

/** 연결 조회·상태·token 복호화 실패를 민감정보 없는 하나의 고정 메시지로 전달한다. */
public final class NotionConnectionUnavailableException extends RuntimeException {

    /** 연결이나 token 세부 정보 없이 현재 연결을 사용할 수 없다는 사실만 제공한다. */
    public NotionConnectionUnavailableException() {
        super("Notion 연결을 사용할 수 없습니다.");
    }
}
