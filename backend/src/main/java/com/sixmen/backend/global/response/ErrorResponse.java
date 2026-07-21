package com.sixmen.backend.global.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.http.HttpStatus;
import java.time.Instant;
import java.util.List;

/**
 * 실패 응답 공통 포맷.
 *
 * <p>규격: {@code success, status, message, errors, path, timestamp}
 *
 * <p>오류 식별은 HTTP {@code status} + {@code message}로 충분하므로 별도의 비즈니스 code 필드는
 * 두지 않는다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(
        boolean success,
        int status,
        String message,
        List<FieldError> errors,
        String path,
        Instant timestamp
) {

    public static ErrorResponse of(HttpStatus status, String message, String path) {
        return new ErrorResponse(false, status.value(), message, null, path, Instant.now());
    }

    public static ErrorResponse of(HttpStatus status, String message, List<FieldError> errors, String path) {
        return new ErrorResponse(false, status.value(), message, errors, path, Instant.now());
    }

    public record FieldError(String field, String rejectedValue, String reason) {
        public static FieldError of(String field, String rejectedValue, String reason) {
            return new FieldError(field, rejectedValue, reason);
        }
    }
}

