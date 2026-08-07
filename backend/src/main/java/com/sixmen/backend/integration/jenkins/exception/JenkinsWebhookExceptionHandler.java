package com.sixmen.backend.integration.jenkins.exception;

import com.sixmen.backend.global.response.ErrorResponse;
import com.sixmen.backend.integration.jenkins.controller.JenkinsConnectionController;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/**
 * Jenkins 웹훅 수신 경로의 예외만 처리한다. <b>경로에 담긴 검증 토큰을 가리는 것이 유일한 목적이다.</b>
 *
 * <p>Why: 수신 URL은 마지막 세그먼트가 검증 토큰이다(ADR-0010 결정 1) — Notification 플러그인이
 * 커스텀 헤더를 보낼 수 없어 경로에 실을 수밖에 없었다. 전역 핸들러는 요청 경로를 그대로 로그와
 * 에러 응답에 담으므로, 토큰이 틀렸을 때 남는 401 로그에 <b>시도된 토큰</b>이, 정상 요청이 다른
 * 예외로 실패하면 <b>유효한 토큰</b>이 그대로 남는다. {@code JenkinsWebhookService}는 토큰을
 * 로깅하지 않도록 짜여 있으나 전역 핸들러가 그 방어를 우회한다(2026-08-03 실측 확인).
 *
 * <p>전역 핸들러를 고치지 않고 이 컨트롤러에만 적용되는 advice로 막는다. 다른 도구의 수신 경로도
 * 같은 형태이지만 각 도구의 판단에 맡긴다.
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = JenkinsConnectionController.class)
public class JenkinsWebhookExceptionHandler {

    /**
     * 수신 경로의 토큰 세그먼트 앞부분. 이 뒤는 통째로 가린다.
     * {@code JenkinsConnectionController}의 {@code @PostMapping("/webhook/{webhookSecret}")}와 짝이다.
     */
    private static final String TOKEN_SEGMENT_PREFIX = "/webhook/";

    private static final String MASK = "***";

    /**
     * 전역 핸들러의 같은 이름 처리와 동일하게 응답하되 경로만 가린다.
     *
     * <p>연동 등록·조회·해제 엔드포인트도 이 advice를 타지만 그 경로에는 토큰이 없어 그대로 남는다.
     *
     * <p>이 컨트롤러가 던지는 {@link ResponseStatusException}은 토큰 검증 실패 401뿐이므로
     * 상태코드별 로그 레벨 분기를 두지 않는다.
     *
     * <p><b>주의</b>: 응답 조립이 {@code GlobalExceptionHandler.handleResponseStatus}와 중복이다.
     * advice는 다른 advice에 위임할 수 없어 감수한 중복이며, <b>전역 핸들러가 기본 메시지나
     * {@link ErrorResponse} 형태를 바꾸면 이 메서드도 같이 맞춰야 한다</b> — 안 맞추면 이
     * 컨트롤러만 다른 모양으로 응답한다.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleResponseStatus(
            ResponseStatusException exception,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.valueOf(exception.getStatusCode().value());
        String message = exception.getReason() != null ? exception.getReason() : "요청을 처리하지 못했습니다.";
        String path = maskToken(request.getRequestURI());

        log.warn("Jenkins 연동 요청 거부: status={}, path={}, message={}", status.value(), path, message);
        return ResponseEntity.status(status).body(ErrorResponse.of(status, message, path));
    }

    /** 토큰 세그먼트가 없으면 경로를 그대로 돌려준다. */
    private String maskToken(String uri) {
        int tokenStart = uri.indexOf(TOKEN_SEGMENT_PREFIX);
        if (tokenStart < 0) {
            return uri;
        }
        return uri.substring(0, tokenStart + TOKEN_SEGMENT_PREFIX.length()) + MASK;
    }
}
