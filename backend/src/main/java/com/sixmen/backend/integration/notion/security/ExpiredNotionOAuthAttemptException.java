package com.sixmen.backend.integration.notion.security;

/** 복호화된 Notion OAuth 시도가 이미 만료되어 callback에 사용할 수 없을 때 발생한다. */
public class ExpiredNotionOAuthAttemptException extends RuntimeException {

    /** state나 쿠키 원문을 노출하지 않는 고정 메시지로 예외를 생성한다. */
    public ExpiredNotionOAuthAttemptException() {
        super("Notion OAuth 시도가 만료되었습니다.");
    }
}
