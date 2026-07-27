package com.sixmen.backend.global.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 업무 규칙 위반 예외의 공통 상위 타입.
 *
 * <p>{@link GlobalExceptionHandler}가 {@code status}와 {@code message}를 그대로 응답에 사용하므로,
 * {@code message}에는 <b>사용자에게 그대로 보여도 되는 문구</b>만 담는다. 내부 구현 정보나 외부
 * 응답 본문은 담지 않는다.
 */
@Getter
public class BusinessException extends RuntimeException {

    private final HttpStatus status;

    public BusinessException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public BusinessException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }
}
