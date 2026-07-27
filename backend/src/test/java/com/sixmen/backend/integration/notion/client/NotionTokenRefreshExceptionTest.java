package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** 갱신 예외가 재시도·재인증 판단용 분류를 보존하면서 민감정보를 숨기는지 검증한다. */
class NotionTokenRefreshExceptionTest {

    /** 호출자는 provider 원문 없이 구조화된 실패 분류로만 다음 인증 정책을 결정해야 한다. */
    @Test
    void keepsStructuredFailure() {
        NotionTokenRefreshException exception = new NotionTokenRefreshException(
                NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED);

        assertThat(exception.failure()).isEqualTo(NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED);
    }

    /** 예외 메시지는 cause에 token이 있더라도 고정 문구만 노출해 로그를 통한 자격 증명 유출을 막아야 한다. */
    @Test
    void usesSafeExceptionMessage() {
        String refreshToken = "secret-refresh-token";
        NotionTokenRefreshException exception = new NotionTokenRefreshException(
                NotionTokenRefreshFailure.NETWORK_ERROR,
                new RuntimeException(refreshToken)
        );

        assertThat(exception.getMessage())
                .isEqualTo("Notion token 갱신에 실패했습니다.")
                .doesNotContain(refreshToken);
    }

    /** 실패 분류가 없으면 상위 계층이 보안 정책을 추측하게 되므로 생성 시점에 거부해야 한다. */
    @Test
    void rejectsMissingFailureCategory() {
        assertThatThrownBy(() -> new NotionTokenRefreshException(null))
                .isInstanceOf(NullPointerException.class);
    }
}
