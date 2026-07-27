package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Notion API 실패 예외가 외부 응답 원문을 노출하지 않는지 검증한다. */
class NotionApiExceptionTest {

    /** provider body나 token이 원인 예외에 있어도 고정된 안전 메시지와 분류만 제공해야 한다. */
    @Test
    void usesSafeMessageAndFailureCategory() {
        String providerBody = "provider-body-with-secret-token";
        NotionApiException exception = new NotionApiException(
                NotionApiFailure.UNKNOWN_PROVIDER_ERROR,
                new IllegalStateException(providerBody)
        );

        assertThat(exception.failure()).isEqualTo(NotionApiFailure.UNKNOWN_PROVIDER_ERROR);
        assertThat(exception.getMessage())
                .doesNotContain(providerBody)
                .doesNotContain("secret-token");
        assertThat(exception.toString())
                .doesNotContain(providerBody)
                .doesNotContain("secret-token");
    }
}
