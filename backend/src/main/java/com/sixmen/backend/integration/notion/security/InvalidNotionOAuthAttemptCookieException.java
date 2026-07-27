package com.sixmen.backend.integration.notion.security;

/** 변조, 형식 오류 또는 복호화 실패로 OAuth 시도 쿠키를 신뢰할 수 없을 때 발생한다. */
public class InvalidNotionOAuthAttemptCookieException extends RuntimeException {

    private static final String SAFE_MESSAGE = "Notion OAuth 시도 쿠키가 유효하지 않습니다.";

    /** 쿠키 원문과 복호화 데이터를 포함하지 않는 고정 메시지로 예외를 생성한다. */
    public InvalidNotionOAuthAttemptCookieException() {
        super(SAFE_MESSAGE);
    }

    /** 내부 원인은 보존하되 외부 메시지는 민감정보 없는 고정 문구만 사용한다. */
    public InvalidNotionOAuthAttemptCookieException(Throwable cause) {
        super(SAFE_MESSAGE, cause);
    }
}
