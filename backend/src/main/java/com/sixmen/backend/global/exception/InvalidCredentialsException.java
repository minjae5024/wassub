package com.sixmen.backend.global.exception;

/**
 * 로그인 자격 증명 실패 (존재하지 않는 이메일 또는 비밀번호 불일치).
 *
 * <p>사용자 존재 여부 누출을 방지하기 위해 두 경우를 동일한 401로 처리한다.
 */
public class InvalidCredentialsException extends RuntimeException {

    private static final String DEFAULT_MESSAGE = "이메일 또는 비밀번호가 올바르지 않습니다.";

    public InvalidCredentialsException() {
        super(DEFAULT_MESSAGE);
    }
}
