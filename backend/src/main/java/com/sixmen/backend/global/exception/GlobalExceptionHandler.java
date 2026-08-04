package com.sixmen.backend.global.exception;

import com.sixmen.backend.global.response.ErrorResponse;
import com.sixmen.backend.global.response.ErrorResponse.FieldError;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.gitlab.exception.SetupTicketInvalidException;
import com.sixmen.backend.workspace.exception.ToolContextException;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshException;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshFailure;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeException;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeFailure;
import com.sixmen.backend.integration.notion.domain.InvalidNotionOAuthReturnPathException;
import com.sixmen.backend.integration.notion.security.ExpiredNotionOAuthAttemptException;
import com.sixmen.backend.integration.notion.security.InvalidNotionOAuthAttemptCookieException;
import com.sixmen.backend.integration.notion.service.InvalidNotionOAuthCallbackException;
import com.sixmen.backend.integration.notion.service.NotionConnectionDisconnectException;
import com.sixmen.backend.integration.notion.service.NotionConnectionUnavailableException;
import com.sixmen.backend.workspace.exception.WorkspaceAlreadyConnectedException;
import com.sixmen.backend.workspace.exception.WorkspaceDeletionException;
import com.sixmen.backend.workspace.exception.WorkspaceMembershipException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Handles controller exceptions with fixed public messages while keeping internal provider details out of responses.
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
    private static final String WORKSPACE_ALREADY_CONNECTED_MESSAGE =
            "이미 다른 워크스페이스에 연결된 GitLab 프로젝트입니다.";
    private static final String WORKSPACE_NOT_CANDIDATE_MESSAGE = "워크스페이스 참여 후보가 아닙니다.";
    private static final String WORKSPACE_ALREADY_MEMBER_MESSAGE = "이미 참여한 워크스페이스입니다.";
    private static final String WORKSPACE_ENDED_MESSAGE = "종료된 워크스페이스입니다.";
    private static final String WORKSPACE_DELETE_NOT_FOUND_MESSAGE = "워크스페이스를 찾을 수 없습니다.";
    private static final String WORKSPACE_DELETE_NOT_OWNER_MESSAGE = "워크스페이스 OWNER만 삭제할 수 있습니다.";
    private static final String WORKSPACE_GITLAB_CLEANUP_FAILED_MESSAGE =
            "GitLab 연동 정리에 실패해 삭제를 중단했습니다. 잠시 후 다시 시도해 주세요.";
    private static final String GITLAB_WORKSPACE_NOT_FOUND_MESSAGE = "워크스페이스를 찾을 수 없습니다.";
    private static final String SETUP_TICKET_INVALID_MESSAGE = "GitLab 인증이 만료되었습니다. 다시 시도해 주세요.";
    private static final String GITLAB_NOT_MEMBER_MESSAGE = "워크스페이스 접근 권한이 없습니다.";
    private static final String GITLAB_NOT_CONNECTED_MESSAGE = "GitLab 프로젝트 연결이 필요합니다.";
    private static final String GITLAB_REAUTH_REQUIRED_MESSAGE = "GitLab 연결을 다시 연결해 주세요.";
    private static final String GITLAB_ACCESS_TOKEN_EXPIRED_MESSAGE =
            "GitLab access token이 만료되었습니다. 워크스페이스 OWNER에게 재발급을 요청하세요.";
    private static final String GITLAB_NOT_OWNER_MESSAGE = "워크스페이스 OWNER만 수행할 수 있습니다.";
    private static final String TOOL_WORKSPACE_NOT_FOUND_MESSAGE = "워크스페이스를 찾을 수 없습니다.";
    private static final String TOOL_NOT_MEMBER_MESSAGE = "워크스페이스 접근 권한이 없습니다.";
    private static final String TOOL_NOT_OWNER_MESSAGE = "워크스페이스 OWNER만 수행할 수 있습니다.";
    private static final String TOOL_NOT_CONNECTED_MESSAGE = "워크스페이스에 해당 도구 연결이 필요합니다.";
    private static final String TOOL_REAUTH_REQUIRED_MESSAGE = "도구 연결을 다시 연결해 주세요.";
    private static final String TOOL_TOKEN_EXPIRED_MESSAGE =
            "도구 access token이 만료되었습니다. 워크스페이스 OWNER에게 재발급을 요청하세요.";
    private static final String GITLAB_FORBIDDEN_MESSAGE = "GitLab 프로젝트 조회 권한이 없습니다.";
    private static final String GITLAB_NOT_FOUND_MESSAGE = "GitLab에서 요청한 대상을 찾을 수 없습니다.";
    private static final String GITLAB_RATE_LIMIT_MESSAGE =
            "GitLab 요청 한도를 초과했습니다. 잠시 후 다시 시도해 주세요.";
    private static final String GITLAB_UNAVAILABLE_MESSAGE =
            "GitLab 서비스에 일시적으로 연결할 수 없습니다.";
    private static final String GITLAB_INVALID_RESPONSE_MESSAGE =
            "GitLab 응답을 처리할 수 없습니다.";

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
     * Spring 표준 {@link ResponseStatusException}. {@link BusinessException}과 같은 패턴이다 —
     * 예외가 지정한 상태코드를 그대로 응답한다.
     *
     * <p>Why: 이 핸들러가 없으면 catch-all {@link #handleUnexpected}가 먼저 잡아 401 등의 의도된
     * 상태코드를 500으로 덮어쓴다. {@code @ExceptionHandler}는 선언 순서가 아니라 <b>더 구체적인
     * 타입</b>을 우선하므로 위치와 무관하게 이 핸들러가 이긴다.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleResponseStatus(
            ResponseStatusException ex,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        String message = ex.getReason() != null ? ex.getReason() : "요청을 처리하지 못했습니다.";
        if (status.is5xxServerError()) {
            log.error("ResponseStatusException: status={}, path={}", status.value(), request.getRequestURI(), ex);
        } else {
            log.warn("ResponseStatusException: status={}, path={}, message={}",
                    status.value(), request.getRequestURI(), message);
        }
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * @Valid 바인딩 실패. 필드 단위 오류를 errors에 담는다.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException exception,
            HttpServletRequest request
    ) {
        List<FieldError> fieldErrors = exception.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();
        return buildValidationResponse(fieldErrors, request);
    }

    /**
     * Converts model attribute and path binding failures into the shared error shape with field details.
     */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<ErrorResponse> handleBind(BindException exception, HttpServletRequest request) {
        List<FieldError> fieldErrors = exception.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();
        return buildValidationResponse(fieldErrors, request);
    }

    /**
     * Returns a generic bad request response when a request parameter type cannot be converted.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        String message = "요청 파라미터 타입이 올바르지 않습니다.";
        log.warn("Type mismatch: name={}, path={}", exception.getName(), request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Returns a generic bad request response when a required request parameter is missing.
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParam(
            MissingServletRequestParameterException exception,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        String message = "필수 요청 파라미터가 누락되었습니다.";
        log.warn("Missing param: name={}, path={}", exception.getParameterName(), request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler({MissingRequestHeaderException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ErrorResponse> handleMalformedRequest(HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        ErrorResponse body = ErrorResponse.of(status, "Invalid request", request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(HttpServletRequest request) {
        HttpStatus status = HttpStatus.NOT_FOUND;
        ErrorResponse body = ErrorResponse.of(status, "Not found", request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Rejects invalid Notion return paths without exposing the rejected value.
     */
    @ExceptionHandler(InvalidNotionOAuthReturnPathException.class)
    public ResponseEntity<ErrorResponse> handleInvalidNotionOAuthReturnPath(
            InvalidNotionOAuthReturnPathException exception,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        String message = "요청값이 허용된 조건을 만족하지 않습니다.";
        log.warn("Invalid request value: path={}", request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Closes invalid Notion OAuth callbacks with a fixed 400 response.
     */
    @ExceptionHandler({
            InvalidNotionOAuthCallbackException.class,
            InvalidNotionOAuthAttemptCookieException.class,
            ExpiredNotionOAuthAttemptException.class
    })
    public ResponseEntity<ErrorResponse> handleInvalidNotionOAuthCallback(HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        log.warn("Invalid Notion OAuth callback: path={}", request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(
                status,
                "Notion OAuth callback 요청이 올바르지 않습니다.",
                request.getRequestURI()
        );
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Maps a missing Notion connection to a fixed reconnect response.
     */
    @ExceptionHandler(NotionConnectionUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleNotionConnectionUnavailable(HttpServletRequest request) {
        log.warn("Notion connection unavailable: path={}", request.getRequestURI());
        return notionError(HttpStatus.CONFLICT, NOTION_RECONNECT_MESSAGE, request);
    }

    /**
     * Maps Notion API failures to public-safe HTTP responses.
     */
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
            case BAD_REQUEST, INVALID_RESPONSE, UNKNOWN_PROVIDER_ERROR, CONFLICT ->
                    notionError(HttpStatus.BAD_GATEWAY, NOTION_BAD_RESPONSE_MESSAGE, request);
        };
    }

    /**
     * Maps Notion token refresh failures to public-safe HTTP responses.
     */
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

    /**
     * revoke 실패를 provider 원문이 아닌 고정 메시지와 HTTP 상태로만 변환한다. 로그에도 failure 분류와 경로만 기록해 token, client secret, provider 응답 원문의 노출을 막는다.
     * TOKEN_REJECTED는 Service가 기존 토큰으로 보고 연결을 삭제하므로 원칙적으로 여기까지 오지 않지만, 계층 순서 오류로 전달되면 해제 성공을 가정하지 않는 502로 처리한다.
     */
    @ExceptionHandler(NotionTokenRevokeException.class)
    public ResponseEntity<ErrorResponse> handleNotionTokenRevokeFailure(
            NotionTokenRevokeException exception,
            HttpServletRequest request
    ) {
        NotionTokenRevokeFailure failure = exception.failure();
        log.warn("Notion token revoke failure: failure={}, path={}", failure, request.getRequestURI());
        return switch (failure) {
            case RATE_LIMITED -> notionError(HttpStatus.TOO_MANY_REQUESTS, NOTION_RATE_LIMIT_MESSAGE, request);
            case PROVIDER_UNAVAILABLE, NETWORK_ERROR ->
                    notionError(HttpStatus.SERVICE_UNAVAILABLE, NOTION_UNAVAILABLE_MESSAGE, request);
            case CLIENT_AUTHENTICATION_FAILED, UNKNOWN_PROVIDER_ERROR, TOKEN_REJECTED ->
                    notionError(HttpStatus.BAD_GATEWAY, NOTION_BAD_RESPONSE_MESSAGE, request);
            case INVALID_RESPONSE -> notionError(HttpStatus.BAD_GATEWAY, NOTION_BAD_RESPONSE_MESSAGE, request);
        };
    }

    /**
     * 복호화 실패는 사용자가 고칠 수 있는 요청 오류가 아니라 서버의 저장 데이터 또는 키 문제다.
     * 안전한 고정 메시지만 반환하고 암호문과 예외 원인은 기록하지 않는다.
     */
    @ExceptionHandler(NotionConnectionDisconnectException.class)
    public ResponseEntity<ErrorResponse> handleNotionConnectionDisconnectFailure(HttpServletRequest request) {
        log.error("Notion connection disconnect failed safely: path={}", request.getRequestURI());
        return notionError(HttpStatus.INTERNAL_SERVER_ERROR, "Notion 연결 정보를 안전하게 처리할 수 없습니다.", request);
    }

    /**
     * Returns a 401 response for invalid JWT access tokens.
     */
    @ExceptionHandler(InvalidTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidToken(
            InvalidTokenException exception,
            HttpServletRequest request
    ) {
        return unauthorized(exception, "Invalid token", request);
    }

    /**
     * setup ticket 만료는 로그인 만료와 구분한다.
     *
     * <p>Why: 401로 내려보내면 클라이언트가 refresh를 시도하고 실패 시 AT/RT를 지운다.
     * 티켓은 로그인 상태와 무관하므로 410으로 "이 자원이 만료됨"만 알린다.
     */
    @ExceptionHandler(SetupTicketInvalidException.class)
    public ResponseEntity<ErrorResponse> handleSetupTicketInvalid(
            SetupTicketInvalidException exception,
            HttpServletRequest request
    ) {
        log.warn("Setup ticket rejected: path={}", request.getRequestURI());
        return gitLabError(HttpStatus.GONE, SETUP_TICKET_INVALID_MESSAGE, request);
    }

    /**
     * Treats illegal arguments from application code as bad requests.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(
            IllegalArgumentException exception,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        ErrorResponse body = ErrorResponse.of(status, exception.getMessage(), request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Returns a conflict response when a GitLab project is already connected elsewhere.
     */
    @ExceptionHandler(WorkspaceAlreadyConnectedException.class)
    public ResponseEntity<ErrorResponse> handleWorkspaceAlreadyConnected(
            WorkspaceAlreadyConnectedException exception,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.CONFLICT;
        log.warn("Workspace already connected: path={}", request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(status, WORKSPACE_ALREADY_CONNECTED_MESSAGE, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Maps workspace membership failures to public-safe responses.
     */
    @ExceptionHandler(WorkspaceMembershipException.class)
    public ResponseEntity<ErrorResponse> handleWorkspaceMembership(
            WorkspaceMembershipException exception,
            HttpServletRequest request
    ) {
        log.warn("Workspace membership refused: reason={}, path={}", exception.reason(), request.getRequestURI());
        return switch (exception.reason()) {
            case NOT_CANDIDATE -> workspaceError(HttpStatus.FORBIDDEN, WORKSPACE_NOT_CANDIDATE_MESSAGE, request);
            case ALREADY_MEMBER -> workspaceError(HttpStatus.CONFLICT, WORKSPACE_ALREADY_MEMBER_MESSAGE, request);
            case WORKSPACE_ENDED -> workspaceError(HttpStatus.CONFLICT, WORKSPACE_ENDED_MESSAGE, request);
        };
    }

    /**
     * Maps workspace deletion and withdrawal failures to public-safe responses.
     *
     * <p>Why: 사유별 상태 코드가 없으면 모두 500으로 나가 클라이언트가 "OWNER 워크스페이스를 먼저
     * 삭제하라" 같은 복구 안내를 할 수 없다.
     */
    @ExceptionHandler(WorkspaceDeletionException.class)
    public ResponseEntity<ErrorResponse> handleWorkspaceDeletion(
            WorkspaceDeletionException exception,
            HttpServletRequest request
    ) {
        log.warn("Workspace deletion refused: reason={}, path={}", exception.reason(), request.getRequestURI());
        return switch (exception.reason()) {
            case WORKSPACE_NOT_FOUND ->
                    workspaceError(HttpStatus.NOT_FOUND, WORKSPACE_DELETE_NOT_FOUND_MESSAGE, request);
            case NOT_OWNER -> workspaceError(HttpStatus.FORBIDDEN, WORKSPACE_DELETE_NOT_OWNER_MESSAGE, request);
            case GITLAB_CLEANUP_FAILED ->
                    workspaceError(HttpStatus.BAD_GATEWAY, WORKSPACE_GITLAB_CLEANUP_FAILED_MESSAGE, request);
        };
    }

    /**
     * Maps dashboard access failures before any provider call is made.
     */
    @ExceptionHandler(GitLabDashboardAccessException.class)
    public ResponseEntity<ErrorResponse> handleGitLabDashboardAccess(
            GitLabDashboardAccessException exception,
            HttpServletRequest request
    ) {
        log.warn("GitLab dashboard access refused: reason={}, path={}", exception.reason(), request.getRequestURI());
        return switch (exception.reason()) {
            case WORKSPACE_NOT_FOUND ->
                    gitLabError(HttpStatus.NOT_FOUND, GITLAB_WORKSPACE_NOT_FOUND_MESSAGE, request);
            case NOT_MEMBER ->
                    gitLabError(HttpStatus.FORBIDDEN, GITLAB_NOT_MEMBER_MESSAGE, request);
            case GITLAB_NOT_CONNECTED ->
                    gitLabError(HttpStatus.CONFLICT, GITLAB_NOT_CONNECTED_MESSAGE, request);
            case REAUTH_REQUIRED ->
                    gitLabError(HttpStatus.CONFLICT, GITLAB_REAUTH_REQUIRED_MESSAGE, request);
            case ACCESS_TOKEN_EXPIRED ->
                    gitLabError(HttpStatus.CONFLICT, GITLAB_ACCESS_TOKEN_EXPIRED_MESSAGE, request);
            case NOT_OWNER ->
                    gitLabError(HttpStatus.FORBIDDEN, GITLAB_NOT_OWNER_MESSAGE, request);
        };
    }

    /**
     * Maps provider-side dashboard failures to public-safe responses.
     */
    @ExceptionHandler(GitLabDashboardApiException.class)
    public ResponseEntity<ErrorResponse> handleGitLabDashboardApi(
            GitLabDashboardApiException exception,
            HttpServletRequest request
    ) {
        // Why: INVALID_RESPONSE는 GitLab 4xx(잘못된 쿼리 값 등)와 역직렬화 실패를 모두 포함한다.
        // 원인 예외를 함께 남기지 않으면 502만 보고는 무엇이 잘못됐는지 알 수 없다.
        log.warn("GitLab dashboard API failure: reason={}, path={}, query={}",
                exception.reason(), request.getRequestURI(), request.getQueryString(), exception);
        return switch (exception.reason()) {
            case FORBIDDEN -> gitLabError(HttpStatus.FORBIDDEN, GITLAB_FORBIDDEN_MESSAGE, request);
            case NOT_FOUND -> gitLabError(HttpStatus.NOT_FOUND, GITLAB_NOT_FOUND_MESSAGE, request);
            case RATE_LIMITED -> gitLabError(HttpStatus.TOO_MANY_REQUESTS, GITLAB_RATE_LIMIT_MESSAGE, request);
            case UNAVAILABLE -> gitLabError(HttpStatus.SERVICE_UNAVAILABLE, GITLAB_UNAVAILABLE_MESSAGE, request);
            case INVALID_RESPONSE -> gitLabError(HttpStatus.BAD_GATEWAY, GITLAB_INVALID_RESPONSE_MESSAGE, request);
        };
    }

    /**
     * Returns a shared 401 response shape without leaking internal labels to the client.
     */
    private ResponseEntity<ErrorResponse> unauthorized(
            RuntimeException exception,
            String label,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.UNAUTHORIZED;
        log.warn("{}: path={}", label, request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(status, exception.getMessage(), request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Returns a 503 response when shared infrastructure like Redis is unavailable.
     */
    @ExceptionHandler({RedisConnectionFailureException.class, QueryTimeoutException.class})
    public ResponseEntity<ErrorResponse> handleRedisFailure(HttpServletRequest request) {
        HttpStatus status = HttpStatus.SERVICE_UNAVAILABLE;
        log.error("Redis connection failure: path={}", request.getRequestURI());
        ErrorResponse body = ErrorResponse.of(status, "일시적인 서비스 장애입니다.", request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * SSE/async 클라이언트가 연결을 끊으면 서블릿 컨테이너가 알린다(탭 닫기·네비게이션·네트워크
     * 끊김·fetch-event-source 재연결). 정상 상황이므로 catch-all이 500 ERROR로 올리지 않게 여기서
     * 조용히 넘긴다 — 클라이언트가 이미 없어 응답 본문도 쓸 수 없어 반환형을 void로 둔다.
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncDisconnect(AsyncRequestNotUsableException exception) {
        log.debug("SSE 클라이언트 연결 종료: {}", exception.getMessage());
    }

    /**
     * Returns a generic 500 response for uncaught exceptions.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception exception, HttpServletRequest request) {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        String message = "서버 오류가 발생했습니다.";
        log.error("Unexpected exception: path={}", request.getRequestURI(), exception);
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Builds the standard validation failure body used by both request body and model binding validation.
     */
    private ResponseEntity<ErrorResponse> buildValidationResponse(
            List<FieldError> fieldErrors,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        String message = "입력값 검증에 실패했습니다.";
        ErrorResponse body = ErrorResponse.of(status, message, fieldErrors, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Creates a workspace-related error response with the shared schema.
     */
    private ResponseEntity<ErrorResponse> workspaceError(
            HttpStatus status,
            String message,
            HttpServletRequest request
    ) {
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Creates a Notion-related error response with the shared schema.
     */
    private ResponseEntity<ErrorResponse> notionError(
            HttpStatus status,
            String message,
            HttpServletRequest request
    ) {
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Maps workspace tool context failures before any provider call is made.
     */
    @ExceptionHandler(ToolContextException.class)
    public ResponseEntity<ErrorResponse> handleToolContext(
            ToolContextException exception,
            HttpServletRequest request
    ) {
        log.warn("Workspace tool context refused: reason={}, path={}", exception.reason(), request.getRequestURI());
        return switch (exception.reason()) {
            case WORKSPACE_NOT_FOUND ->
                    gitLabError(HttpStatus.NOT_FOUND, TOOL_WORKSPACE_NOT_FOUND_MESSAGE, request);
            case NOT_MEMBER ->
                    gitLabError(HttpStatus.FORBIDDEN, TOOL_NOT_MEMBER_MESSAGE, request);
            case NOT_OWNER ->
                    gitLabError(HttpStatus.FORBIDDEN, TOOL_NOT_OWNER_MESSAGE, request);
            case TOOL_NOT_CONNECTED ->
                    gitLabError(HttpStatus.CONFLICT, TOOL_NOT_CONNECTED_MESSAGE, request);
            case TOKEN_MISSING, REAUTH_REQUIRED ->
                    gitLabError(HttpStatus.CONFLICT, TOOL_REAUTH_REQUIRED_MESSAGE, request);
            case TOKEN_EXPIRED ->
                    gitLabError(HttpStatus.CONFLICT, TOOL_TOKEN_EXPIRED_MESSAGE, request);
        };
    }

    /**
     * Creates a GitLab dashboard error response with the shared schema.
     */
    private ResponseEntity<ErrorResponse> gitLabError(
            HttpStatus status,
            String message,
            HttpServletRequest request
    ) {
        ErrorResponse body = ErrorResponse.of(status, message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Converts Spring field errors into the API field error shape.
     */
    private FieldError toFieldError(org.springframework.validation.FieldError error) {
        return FieldError.of(error.getField(), String.valueOf(error.getRejectedValue()), error.getDefaultMessage());
    }
}
