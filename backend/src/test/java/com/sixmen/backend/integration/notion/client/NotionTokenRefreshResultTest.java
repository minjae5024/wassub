package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Notion token 갱신 결과의 인증 계약과 token 비노출 규칙을 검증한다. */
class NotionTokenRefreshResultTest {

    /** 갱신 응답의 새 refresh token은 회전 여부 판단에만 쓰고 문자열 표현에는 절대 남기지 않는다. */
    @Test
    void acceptsBearerResultAndReportsRefreshRotation() {
        NotionTokenRefreshResult result = new NotionTokenRefreshResult("new-access", "bearer", "new-refresh");

        assertThat(result.hasRotatedRefreshToken()).isTrue();
        assertThat(result.toString()).doesNotContain("new-access", "new-refresh");
    }

    /** access token 누락과 bearer 이외 인증 방식은 잘못된 provider 응답이므로 즉시 거부해야 한다. */
    @Test
    void rejectsMissingAccessTokenAndNonBearerType() {
        assertThatThrownBy(() -> new NotionTokenRefreshResult(" ", "bearer", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionTokenRefreshResult("access", "mac", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** 선택 refresh token이 제공된 경우 공백 값은 유효한 회전 token으로 오인될 수 있어 거부해야 한다. */
    @Test
    void rejectsBlankRefreshTokenWhenPresent() {
        assertThatThrownBy(() -> new NotionTokenRefreshResult("access", "bearer", " "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
