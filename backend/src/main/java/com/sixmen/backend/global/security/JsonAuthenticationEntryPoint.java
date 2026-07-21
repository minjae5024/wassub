package com.sixmen.backend.global.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * 인증 실패(401)를 {@link com.sixmen.backend.global.response.ErrorResponse} JSON으로 변환한다.
 *
 * <p>{@code @RestControllerAdvice}가 잡지 못하는 Security 필터 단의 인증 예외를 처리한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JsonAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final SecurityErrorResponseSender sender;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        log.warn("Authentication failed: path={}, reason={}", request.getRequestURI(), authException.getMessage());
        sender.send(response, HttpStatus.UNAUTHORIZED, "인증이 필요합니다.", request);
    }
}

