package com.sixmen.backend.global.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/**
 * 성공 응답 공통 포맷.
 *
 * <p>규격: {@code success, status, message, data, timestamp}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
        boolean success,
        int status,
        String message,
        T data,
        Instant timestamp
) {

    private static final String DEFAULT_SUCCESS_MESSAGE = "OK";

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(true, 200, DEFAULT_SUCCESS_MESSAGE, data, Instant.now());
    }

    public static <T> ApiResponse<T> success(int status, String message, T data) {
        return new ApiResponse<>(true, status, message, data, Instant.now());
    }

    public static <T> ApiResponse<T> success(String message, T data) {
        return new ApiResponse<>(true, 200, message, data, Instant.now());
    }

    public static ApiResponse<Void> empty() {
        return new ApiResponse<>(true, 200, DEFAULT_SUCCESS_MESSAGE, null, Instant.now());
    }
}
