package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** token 교환 실패의 구조화 정보와 민감정보 없는 예외 메시지를 검증한다. */
class NotionTokenExchangeExceptionTest {

    /** 실패 모델은 HTTP 오류 상태와 공급자 code를 보존해 상위 계층이 원인을 분류할 수 있어야 한다. */
    @Test
    void keepsStructuredFailure() {
        NotionTokenExchangeFailure failure = new NotionTokenExchangeFailure(400, "invalid_grant");
        NotionTokenExchangeException exception = new NotionTokenExchangeException(failure);

        assertThat(exception.failure()).isEqualTo(failure);
    }

    /** 예외 메시지는 공급자 code, token, Client Secret과 하위 원인의 민감 메시지를 포함하지 않아야 한다. */
    @Test
    void usesSafeExceptionMessage() {
        String errorCode = "invalid_grant";
        String accessToken = "secret-access-token";
        String clientSecret = "secret-client-secret";
        RuntimeException cause = new RuntimeException(accessToken + clientSecret);
        NotionTokenExchangeException exception = new NotionTokenExchangeException(
                new NotionTokenExchangeFailure(400, errorCode),
                cause
        );

        assertThat(exception.getMessage())
                .doesNotContain(errorCode)
                .doesNotContain(accessToken)
                .doesNotContain(clientSecret);
        assertThat(exception.getCause()).isSameAs(cause);
    }

    /** 실패 모델은 HTTP 오류 범위와 비어 있지 않은 code만 허용한다. */
    @Test
    void rejectsInvalidFailureValues() {
        assertThatThrownBy(() -> new NotionTokenExchangeFailure(200, "invalid_grant"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionTokenExchangeFailure(400, " "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
