package com.sixmen.backend.integration.notion.domain;

/** 설정된 내부 복귀 경로 목록에 없는 returnPath 요청을 나타낸다. */
public class InvalidNotionOAuthReturnPathException extends IllegalArgumentException {

    /** 실제 입력값은 로그나 응답에 노출하지 않도록 고정 메시지만 사용한다. */
    public InvalidNotionOAuthReturnPathException() {
        super("허용되지 않은 Notion OAuth returnPath입니다.");
    }
}
