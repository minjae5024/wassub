package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 실제 HTTP 구현 없이 authorization code 교환 경계의 최소 계약을 검증한다. */
class NotionTokenClientTest {

    /** Client 구현은 authorization code를 받아 내부 token 교환 결과를 반환해야 한다. */
    @Test
    void definesAuthorizationCodeExchangeContract() {
        NotionTokenExchangeResult expected = new NotionTokenExchangeResult(
                "access-token",
                "bearer",
                null,
                "bot-id",
                "workspace-id",
                null,
                null,
                new NotionOwnerInfo("user", "owner-id"),
                null
        );
        NotionTokenClient client = authorizationCode -> expected;

        assertThat(client.exchangeAuthorizationCode("authorization-code")).isSameAs(expected);
    }
}
