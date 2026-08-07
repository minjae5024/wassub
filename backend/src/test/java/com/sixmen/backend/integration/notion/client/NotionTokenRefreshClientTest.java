package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 갱신 client 경계가 원본 refresh token을 입력으로 받아 새 token 결과를 반환하는지 검증한다. */
class NotionTokenRefreshClientTest {

    /** provider 구현은 refresh token을 밖으로 노출하지 않고 경계 내부에서만 소비한 뒤 갱신 결과로 반환해야 한다. */
    @Test
    void invokesRefreshContractWithExistingRefreshToken() {
        NotionTokenRefreshClient client = refreshToken -> {
            assertThat(refreshToken).isEqualTo("current-refresh-token");
            return new NotionTokenRefreshResult("new-access-token", "bearer", "new-refresh-token");
        };

        NotionTokenRefreshResult result = client.refresh("current-refresh-token");

        assertThat(result.accessToken()).isEqualTo("new-access-token");
    }
}
