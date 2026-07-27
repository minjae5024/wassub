package com.sixmen.backend.global.exception;

import com.sixmen.backend.global.response.ErrorResponse;
import com.sixmen.backend.global.response.ErrorResponse.FieldError;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshException;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshFailure;
import com.sixmen.backend.integration.notion.domain.InvalidNotionOAuthReturnPathException;
import com.sixmen.backend.integration.notion.security.ExpiredNotionOAuthAttemptException;
import com.sixmen.backend.integration.notion.security.InvalidNotionOAuthAttemptCookieException;
import com.sixmen.backend.integration.notion.service.InvalidNotionOAuthCallbackException;
import com.sixmen.backend.integration.notion.service.NotionConnectionUnavailableException;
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

    private static final String NOTION_RECONNECT_MESSAGE = "Notion 연결을 다시 연결해 주세요.";
    private static final String NOTION_FORBIDDEN_MESSAGE = "Notion 연결의 권한이 부족합니다.";
    private static final String NOTION_NOT_FOUND_MESSAGE = "Notion에서 요청한 대상을 찾을 수 없습니다.";
    private static final String NOTION_RATE_LIMIT_MESSAGE =
            "Notion 요청 한도를 초과했습니다. 잠시 후 다시 시도해 주세요.";
    private static final String NOTION_UNAVAILABLE_MESSAGE =
            "Notion 서비스에 일시적으로 연결할 수 없습니다.";
    private static final String NOTION_BAD_RESPONSE_MESSAGE =
            "Notion 서비스 응답을 처리할 수 없습니다.";


    /**
     * 업무 규칙 위반. 예외가 지정한 상태코드와 메시지를 그대로 응답한다.
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException ex, HttpServletRequest request) {
        HttpStatus status = ex.getStatus();
        if (status.is5xxServerError()) {
            log.error("Business exception: status={}, path={}", status.value(), request.getRequestURI(), ex);
        } else {
            log.warn("Business exception: status={}, path={}, message={}",
                    status.value(), request.getRequestURI(), ex.getMessage());
        }
        ErrorResponse body = ErrorResponse.of(status, ex.getMessage(), request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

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

    /**
     * 요청값으로 도메인 불변식을 위반한 경우 입력 오류로 응답한다.
     * 예외 메시지에는 외부 설정이나 민감정보가 섞일 수 있으므로 응답과 로그에 그대로 노출하지 않는다.
     */
    @ExceptionHandler(InvalidNotionOAuthReturnPathException.class)
    public ResponseEntity<ErrorResponse> handleInvalidNotionOAuthReturnPath(
            InvalidNotionOAuthReturnPathException ex, HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        String message = "요청값이 허용된 조건을 만족하지 않습니다.";
        log.warn("Invalid request value: path={}", request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /** 신뢰할 callback 문맥이 없는 요청은 redirect하지 않고 민감정보 없는 400 응답으로 종료한다. */
    @ExceptionHandler({
            InvalidNotionOAuthCallbackException.class,
            InvalidNotionOAuthAttemptCookieException.class,
            ExpiredNotionOAuthAttemptException.class
    })
    public ResponseEntity<ErrorResponse> handleInvalidNotionOAuthCallback(HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        log.warn("Invalid Notion OAuth callback: path={}", request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(
                status, "Notion OAuth callback 요청이 올바르지 않습니다.", request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /** 저장 연결이 없거나 재인증이 필요하면 provider 401 대신 재연결이 필요한 409로 응답한다. */
    @ExceptionHandler(NotionConnectionUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleNotionConnectionUnavailable(HttpServletRequest request) {
        log.warn("Notion connection unavailable: path={}", request.getRequestURI());
        return notionError(HttpStatus.CONFLICT, NOTION_RECONNECT_MESSAGE, request);
    }

    /** resource API 실패 enum만 상태 정책으로 변환하고 예외 원인과 provider 원문은 기록하지 않는다. */
    @ExceptionHandler(NotionApiException.class)
    public ResponseEntity<ErrorResponse> handleNotionApiFailure(
            NotionApiException exception,
            HttpServletRequest request
    ) {
        NotionApiFailure failure = exception.failure();
        log.warn("Notion API failure: failure={}, path={}", failure, request.getRequestURI());
        return switch (failure) {
            case UNAUTHORIZED -> notionError(HttpStatus.CONFLICT, NOTION_RECONNECT_MESSAGE, request);
            case FORBIDDEN -> notionError(HttpStatus.FORBIDDEN, NOTION_FORBIDDEN_MESSAGE, request);
            case NOT_FOUND -> notionError(HttpStatus.NOT_FOUND, NOTION_NOT_FOUND_MESSAGE, request);
            case RATE_LIMITED -> notionError(HttpStatus.TOO_MANY_REQUESTS, NOTION_RATE_LIMIT_MESSAGE, request);
            case PROVIDER_UNAVAILABLE, NETWORK_ERROR ->
                    notionError(HttpStatus.SERVICE_UNAVAILABLE, NOTION_UNAVAILABLE_MESSAGE, request);
            case INVALID_RESPONSE, UNKNOWN_PROVIDER_ERROR, CONFLICT ->
                    notionError(HttpStatus.BAD_GATEWAY, NOTION_BAD_RESPONSE_MESSAGE, request);
        };
    }

    /** 401 처리 중 token 갱신 실패도 안전한 고정 메시지로 변환하고 failure와 path만 기록한다. */
    @ExceptionHandler(NotionTokenRefreshException.class)
    public ResponseEntity<ErrorResponse> handleNotionTokenRefreshFailure(
            NotionTokenRefreshException exception,
            HttpServletRequest request
    ) {
        NotionTokenRefreshFailure failure = exception.failure();
        log.warn("Notion token refresh failure: failure={}, path={}", failure, request.getRequestURI());
        return switch (failure) {
            case REAUTHENTICATION_REQUIRED ->
                    notionError(HttpStatus.CONFLICT, NOTION_RECONNECT_MESSAGE, request);
            case RATE_LIMITED -> notionError(HttpStatus.TOO_MANY_REQUESTS, NOTION_RATE_LIMIT_MESSAGE, request);
            case PROVIDER_UNAVAILABLE, NETWORK_ERROR ->
                    notionError(HttpStatus.SERVICE_UNAVAILABLE, NOTION_UNAVAILABLE_MESSAGE, request);
            case INVALID_RESPONSE, UNKNOWN_PROVIDER_ERROR ->
                    notionError(HttpStatus.BAD_GATEWAY, NOTION_BAD_RESPONSE_MESSAGE, request);
        };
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

    private ResponseEntity<ErrorResponse> notionError(
            HttpStatus status,
            String message,
            HttpServletRequest request
    ) {
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    private FieldError toFieldError(org.springframework.validation.FieldError error) {
        return FieldError.of(error.getField(), String.valueOf(error.getRejectedValue()), error.getDefaultMessage());
    }
}
