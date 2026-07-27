package com.sixmen.backend.integration.notion.security;

import com.sixmen.backend.integration.notion.domain.NotionOAuthAttempt;

/** Notion OAuth 시도 객체와 암호화된 쿠키 문자열 사이의 변환 경계다. */
public interface NotionOAuthAttemptCookieCodec {

    /** OAuth 시도를 브라우저 쿠키에 저장할 수 있는 인증 암호문으로 변환한다. */
    String encode(NotionOAuthAttempt attempt);

    /** 인증과 형식 검증을 통과한 쿠키 문자열을 OAuth 시도로 복원한다. */
    NotionOAuthAttempt decode(String encodedCookie);
}
