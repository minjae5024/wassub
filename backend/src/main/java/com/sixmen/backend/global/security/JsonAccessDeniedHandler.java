package com.sixmen.backend.global.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * 인가 실패(403)를 {@link com.sixmen.backend.global.response.ErrorResponse} JSON으로 변환한다.
 *
 * <p>인증은 통과했지만 권한이 부족한 경우를 처리한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JsonAccessDeniedHandler implements AccessDeniedHandler {

    private final SecurityErrorResponseSender sender;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        log.warn("Access denied: path={}, reason={}", request.getRequestURI(), accessDeniedException.getMessage());
        sender.send(response, HttpStatus.FORBIDDEN, "접근 권한이 없습니다.", request);
    }
}

