package com.sixmen.backend.global.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.global.response.ErrorResponse;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshException;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshFailure;
import com.sixmen.backend.integration.notion.service.NotionConnectionUnavailableException;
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
import org.springframework.mock.web.MockHttpServletRequest;

/** Notion 연결과 provider 실패가 민감정보 없는 공통 오류 응답으로 변환되는지 검증한다. */
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    private static final String DIAGNOSIS_PATH = "/api/v1/notion/connection/diagnosis";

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
