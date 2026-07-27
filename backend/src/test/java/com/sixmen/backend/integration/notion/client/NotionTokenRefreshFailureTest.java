package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 갱신 실패가 후속 재인증 정책에 필요한 제한된 분류만 제공하는지 검증한다. */
class NotionTokenRefreshFailureTest {

    /** provider의 세부 오류는 보존하지 않고 호출 계층이 안전하게 분기할 수 있는 분류만 공개해야 한다. */
    @Test
    void exposesOnlySupportedRefreshFailureCategories() {
        assertThat(NotionTokenRefreshFailure.values()).containsExactly(
                NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED,
                NotionTokenRefreshFailure.RATE_LIMITED,
                NotionTokenRefreshFailure.PROVIDER_UNAVAILABLE,
                NotionTokenRefreshFailure.NETWORK_ERROR,
                NotionTokenRefreshFailure.INVALID_RESPONSE,
                NotionTokenRefreshFailure.UNKNOWN_PROVIDER_ERROR
        );
    }
}
