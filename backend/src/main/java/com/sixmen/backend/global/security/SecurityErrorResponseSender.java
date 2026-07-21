package com.sixmen.backend.global.security;

import com.sixmen.backend.global.response.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Security 필터 체인에서 발생한 예외를 {@link ErrorResponse} 공통 포맷으로 직렬화해 응답 본문에 쓴다.
 *
 * <p>EntryPoint(401)와 AccessDeniedHandler(403)가 공통으로 사용한다. Security 필터는
 * {@code @RestControllerAdvice}를 거치지 않으므로 별도 직렬화 경로가 필요하다.
 */
@Component
@RequiredArgsConstructor
public class SecurityErrorResponseSender {

    private final ObjectMapper objectMapper;

    public void send(HttpServletResponse response, HttpStatus status, String message, HttpServletRequest request) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}

