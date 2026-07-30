package com.sixmen.backend.integration.notion.service;

/**
 * 저장된 token을 복호화하지 못해 provider revoke를 안전하게 수행할 수 없음을 나타낸다.
 * 암호문·키·원인 메시지는 외부 응답과 로그에 노출하지 않도록 원인을 보존하지 않는다.
 */
public final class NotionConnectionDisconnectException extends RuntimeException {

    private static final String SAFE_MESSAGE = "Notion 연결 정보를 안전하게 처리할 수 없습니다.";

    /** DB 또는 키 손상은 사용자 입력 문제가 아니므로 고정된 안전 메시지만 상위 계층에 전달한다. */
    public NotionConnectionDisconnectException() {
        super(SAFE_MESSAGE);
    }
}
