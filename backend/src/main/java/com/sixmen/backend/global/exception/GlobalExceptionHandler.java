package com.sixmen.backend.global.exception;

import com.sixmen.backend.global.response.ErrorResponse;
import com.sixmen.backend.global.response.ErrorResponse.FieldError;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * 전역 예외 처리.
 *
 * <p>컨트롤러에서 try-catch를 피하기 위한 공통 핸들러. 민감정보(토큰·비밀번호·웹훅 secret 등)는
 * 응답이나 로그에 남기지 않는다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {


    /**
     * @Valid 바인딩 실패. 필드 단위 오류를 errors에 담는다.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request
    ) {
        List<FieldError> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();
        return buildValidationResponse(fieldErrors, request);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ErrorResponse> handleBind(BindException ex, HttpServletRequest request) {
        List<FieldError> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();
        return buildValidationResponse(fieldErrors, request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        String message = "요청 파라미터 타입이 올바르지 않습니다.";
        log.warn("Type mismatch: name={}, path={}", ex.getName(), request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParam(
            MissingServletRequestParameterException ex, HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        String message = "필수 요청 파라미터가 누락되었습니다.";
        log.warn("Missing param: name={}, path={}", ex.getParameterName(), request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleInvalidCredentials(
            InvalidCredentialsException ex, HttpServletRequest request
    ) {
        return unauthorized(ex, "Invalid credentials", request);
    }

    @ExceptionHandler(InvalidTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidToken(
            InvalidTokenException ex, HttpServletRequest request
    ) {
        return unauthorized(ex, "Invalid token", request);
    }

    @ExceptionHandler(DuplicateEmailException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateEmail(
            DuplicateEmailException ex, HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.CONFLICT;
        ErrorResponse body = ErrorResponse.of(status, ex.getMessage(), request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(
            IllegalArgumentException ex, HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        ErrorResponse body = ErrorResponse.of(status, ex.getMessage(), request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * 401 인증 예외 공통 처리. 응답 본문에는 예외의 message를, 로그에는 분류용 label을 사용한다.
     */
    private ResponseEntity<ErrorResponse> unauthorized(
            RuntimeException ex, String label, HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.UNAUTHORIZED;
        log.warn("{}: path={}", label, request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(status, ex.getMessage(), request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler({RedisConnectionFailureException.class, QueryTimeoutException.class})
    public ResponseEntity<ErrorResponse> handleRedisFailure(HttpServletRequest request) {
        HttpStatus status = HttpStatus.SERVICE_UNAVAILABLE;
        log.error("Redis connection failure: path={}", request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(
                status, "일시적인 서비스 장애입니다.", request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * 처리하지 못한 예외. 내부 구현 노출 없이 공통 메시지로 응답한다.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        String message = "서버 오류가 발생했습니다.";
        log.error("Unexpected exception: path={}", request.getRequestURI(), ex);
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    private ResponseEntity<ErrorResponse> buildValidationResponse(
            List<FieldError> fieldErrors, HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        String message = "입력값 검증에 실패했습니다.";
        ErrorResponse body = ErrorResponse.of(status, message, fieldErrors, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    private FieldError toFieldError(org.springframework.validation.FieldError error) {
        return FieldError.of(error.getField(), String.valueOf(error.getRejectedValue()), error.getDefaultMessage());
    }
}
