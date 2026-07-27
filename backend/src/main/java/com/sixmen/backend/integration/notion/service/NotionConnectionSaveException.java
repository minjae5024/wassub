package com.sixmen.backend.integration.notion.service;

/** token 암호화나 연결 저장 실패를 민감정보 없는 고정 메시지로 callback 계층에 전달한다. */
public class NotionConnectionSaveException extends RuntimeException {

    /** 내부 원인은 유지하되 사용자용 메시지에는 provider 응답이나 token을 포함하지 않는다. */
    public NotionConnectionSaveException(Throwable cause) {
        super("Notion 연결 정보를 안전하게 저장하지 못했습니다.", cause);
    }
}
