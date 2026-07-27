package com.sixmen.backend.global.exception;

/**
 * RT 검증 실패 (서명 무효, 만료, type 불일치, 저장된 RT와 불일치 등).
 */
public class InvalidTokenException extends RuntimeException {

    private static final String DEFAULT_MESSAGE = "유효하지 않은 토큰입니다.";

    public InvalidTokenException() {
        super(DEFAULT_MESSAGE);
    }

    public InvalidTokenException(String message) {
        super(message);
    }
}
