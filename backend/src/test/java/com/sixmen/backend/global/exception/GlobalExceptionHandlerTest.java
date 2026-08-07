package com.sixmen.backend.global.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.global.response.ErrorResponse;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardAccessException;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshException;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshFailure;
import com.sixmen.backend.integration.notion.service.NotionConnectionUnavailableException;
import com.sixmen.backend.workspace.exception.WorkspaceAlreadyConnectedException;
import com.sixmen.backend.workspace.exception.WorkspaceMembershipException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;

/** Notion 연결과 provider 실패가 민감정보 없는 공통 오류 응답으로 변환되는지 검증한다. */
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    private static final String DIAGNOSIS_PATH =
            "/api/workspaces/10/integrations/notion/connection/diagnosis";

    private GlobalExceptionHandler handler;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
        request = new MockHttpServletRequest("GET", DIAGNOSIS_PATH);
    }

    /** 연결을 사용할 수 없으면 provider 401을 노출하지 않고 재연결이 필요한 409로 응답해야 한다. */
    @Test
    void unavailableConnectionReturnsConflict() {
        ResponseEntity<ErrorResponse> response =
                handler.handleNotionConnectionUnavailable(request);

        assertResponse(response, 409, "Notion 연결을 다시 연결해 주세요.");
    }

    /** resource API 실패 enum은 외부 원문 없이 고정된 상태와 메시지로만 변환해야 한다. */
    @ParameterizedTest
    @MethodSource("apiFailureMappings")
    void apiFailureReturnsSafeMappedResponse(
            NotionApiFailure failure,
            int expectedStatus,
            String expectedMessage
    ) {
        ResponseEntity<ErrorResponse> response =
                handler.handleNotionApiFailure(new NotionApiException(failure), request);

        assertResponse(response, expectedStatus, expectedMessage);
    }

    /** 401 처리 중 token 갱신 실패도 같은 공개 상태 정책과 고정 메시지로 변환해야 한다. */
    @ParameterizedTest
    @MethodSource("tokenRefreshFailureMappings")
    void tokenRefreshFailureReturnsSafeMappedResponse(
            NotionTokenRefreshFailure failure,
            int expectedStatus,
            String expectedMessage
    ) {
        ResponseEntity<ErrorResponse> response = handler.handleNotionTokenRefreshFailure(
                new NotionTokenRefreshException(failure), request);

        assertResponse(response, expectedStatus, expectedMessage);
    }

    /** handler 로그와 응답은 예외 cause의 provider body, token, secret을 출력하지 않아야 한다. */
    @Test
    void apiFailureHidesProviderCauseFromResponseAndLogs(CapturedOutput output) {
        String providerSecret = "provider-body-access-token-client-secret";
        NotionApiException exception = new NotionApiException(
                NotionApiFailure.UNKNOWN_PROVIDER_ERROR,
                new IllegalStateException(providerSecret)
        );

        ResponseEntity<ErrorResponse> response = handler.handleNotionApiFailure(exception, request);

        assertResponse(response, 502, "Notion 서비스 응답을 처리할 수 없습니다.");
        assertThat(response.getBody().toString()).doesNotContain(providerSecret);
        assertThat(output.getAll()).doesNotContain(providerSecret);
    }

    /** 이미 다른 워크스페이스에 연결된 GitLab 프로젝트는 409로 응답해야 한다. */
    @Test
    void workspaceAlreadyConnectedReturnsConflict() {
        ResponseEntity<ErrorResponse> response = handler.handleWorkspaceAlreadyConnected(
                new WorkspaceAlreadyConnectedException("project 502 already connected to workspace 10"), request);

        assertResponse(response, 409, "이미 다른 워크스페이스에 연결된 GitLab 프로젝트입니다.");
    }

    /**
     * 대시보드 접근 거절 사유별로 고정된 상태·메시지로 매핑해야 한다.
     *
     * <p>{@code handleGitLabDashboardAccess}의 switch는 exhaustive이므로 {@code Reason}에 값을
     * 추가하면 컴파일이 깨진다. 이 테스트는 그때 상태 코드까지 함께 정하도록 남겨둔다.
     */
    @ParameterizedTest
    @MethodSource("dashboardAccessFailureMappings")
    void gitLabDashboardAccessFailureReturnsSafeMappedResponse(
            GitLabDashboardAccessException.Reason reason,
            int expectedStatus,
            String expectedMessage
    ) {
        ResponseEntity<ErrorResponse> response = handler.handleGitLabDashboardAccess(
                new GitLabDashboardAccessException(reason), request);

        assertResponse(response, expectedStatus, expectedMessage);
    }

    /** Reason 전체가 매핑 표에 들어 있어야 한다 — 새 값을 추가하고 표를 잊는 것을 막는다. */
    @Test
    void dashboardAccessMappingCoversEveryReason() {
        assertThat(dashboardAccessFailureMappings().map(arguments -> arguments.get()[0]))
                .containsExactlyInAnyOrder((Object[]) GitLabDashboardAccessException.Reason.values());
    }

    private static Stream<Arguments> dashboardAccessFailureMappings() {
        return Stream.of(
                Arguments.of(GitLabDashboardAccessException.Reason.WORKSPACE_NOT_FOUND, 404,
                        "워크스페이스를 찾을 수 없습니다."),
                Arguments.of(GitLabDashboardAccessException.Reason.NOT_MEMBER, 403,
                        "워크스페이스 접근 권한이 없습니다."),
                Arguments.of(GitLabDashboardAccessException.Reason.GITLAB_NOT_CONNECTED, 409,
                        "GitLab 프로젝트 연결이 필요합니다."),
                Arguments.of(GitLabDashboardAccessException.Reason.REAUTH_REQUIRED, 409,
                        "GitLab 연결을 다시 연결해 주세요."),
                Arguments.of(GitLabDashboardAccessException.Reason.ACCESS_TOKEN_EXPIRED, 409,
                        "GitLab access token이 만료되었습니다. 워크스페이스 OWNER에게 재발급을 요청하세요."),
                Arguments.of(GitLabDashboardAccessException.Reason.NOT_OWNER, 403,
                        "워크스페이스 OWNER만 수행할 수 있습니다.")
        );
    }

    /** 워크스페이스 참여 거절 사유별로 고정된 상태·메시지로 매핑해야 한다. */
    @ParameterizedTest
    @MethodSource("membershipFailureMappings")
    void workspaceMembershipFailureReturnsSafeMappedResponse(
            WorkspaceMembershipException.Reason reason,
            int expectedStatus,
            String expectedMessage
    ) {
        ResponseEntity<ErrorResponse> response = handler.handleWorkspaceMembership(
                new WorkspaceMembershipException(reason, "internal detail"), request);

        assertResponse(response, expectedStatus, expectedMessage);
    }

    private static Stream<Arguments> membershipFailureMappings() {
        return Stream.of(
                Arguments.of(WorkspaceMembershipException.Reason.NOT_CANDIDATE, 403,
                        "워크스페이스 참여 후보가 아닙니다."),
                Arguments.of(WorkspaceMembershipException.Reason.ALREADY_MEMBER, 409,
                        "이미 참여한 워크스페이스입니다."),
                Arguments.of(WorkspaceMembershipException.Reason.WORKSPACE_ENDED, 409,
                        "종료된 워크스페이스입니다.")
        );
    }

    private void assertResponse(ResponseEntity<ErrorResponse> response, int status, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().message()).isEqualTo(message);
        assertThat(response.getBody().path()).isEqualTo(DIAGNOSIS_PATH);
    }

    private static Stream<Arguments> apiFailureMappings() {
        return Stream.of(
                Arguments.of(NotionApiFailure.UNAUTHORIZED, 409, "Notion 연결을 다시 연결해 주세요."),
                Arguments.of(NotionApiFailure.FORBIDDEN, 403, "Notion 연결의 권한이 부족합니다."),
                Arguments.of(NotionApiFailure.NOT_FOUND, 404, "Notion에서 요청한 대상을 찾을 수 없습니다."),
                Arguments.of(NotionApiFailure.RATE_LIMITED, 429,
                        "Notion 요청 한도를 초과했습니다. 잠시 후 다시 시도해 주세요."),
                Arguments.of(NotionApiFailure.PROVIDER_UNAVAILABLE, 503,
                        "Notion 서비스에 일시적으로 연결할 수 없습니다."),
                Arguments.of(NotionApiFailure.NETWORK_ERROR, 503,
                        "Notion 서비스에 일시적으로 연결할 수 없습니다."),
                Arguments.of(NotionApiFailure.INVALID_RESPONSE, 502,
                        "Notion 서비스 응답을 처리할 수 없습니다."),
                Arguments.of(NotionApiFailure.UNKNOWN_PROVIDER_ERROR, 502,
                        "Notion 서비스 응답을 처리할 수 없습니다."),
                Arguments.of(NotionApiFailure.CONFLICT, 502,
                        "Notion 서비스 응답을 처리할 수 없습니다.")
        );
    }

    private static Stream<Arguments> tokenRefreshFailureMappings() {
        return Stream.of(
                Arguments.of(NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED, 409,
                        "Notion 연결을 다시 연결해 주세요."),
                Arguments.of(NotionTokenRefreshFailure.RATE_LIMITED, 429,
                        "Notion 요청 한도를 초과했습니다. 잠시 후 다시 시도해 주세요."),
                Arguments.of(NotionTokenRefreshFailure.PROVIDER_UNAVAILABLE, 503,
                        "Notion 서비스에 일시적으로 연결할 수 없습니다."),
                Arguments.of(NotionTokenRefreshFailure.NETWORK_ERROR, 503,
                        "Notion 서비스에 일시적으로 연결할 수 없습니다."),
                Arguments.of(NotionTokenRefreshFailure.INVALID_RESPONSE, 502,
                        "Notion 서비스 응답을 처리할 수 없습니다."),
                Arguments.of(NotionTokenRefreshFailure.UNKNOWN_PROVIDER_ERROR, 502,
                        "Notion 서비스 응답을 처리할 수 없습니다.")
        );
    }
}
