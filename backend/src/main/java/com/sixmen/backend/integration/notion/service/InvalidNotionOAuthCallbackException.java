package com.sixmen.backend.integration.notion.service;

/** 신뢰할 OAuth Attempt나 일치하는 state가 없어 redirect할 수 없는 callback을 나타낸다. */
public class InvalidNotionOAuthCallbackException extends RuntimeException {

    public InvalidNotionOAuthCallbackException() {
        super("Notion OAuth callback 요청이 올바르지 않습니다.");
    }
}
