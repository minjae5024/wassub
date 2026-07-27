package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Notion token 교환 결과의 필수값, refresh 지원 여부와 토큰 비노출 규칙을 검증한다. */
class NotionTokenExchangeResultTest {

    private static final String ACCESS_TOKEN = "secret-access-token";
    private static final String REFRESH_TOKEN = "secret-refresh-token";
    private static final NotionOwnerInfo OWNER = new NotionOwnerInfo("user", "owner-user-id");

    /** 필수 응답값이 모두 있으면 optional 필드가 null이어도 결과를 생성할 수 있어야 한다. */
    @Test
    void createsResultWithoutOptionalValues() {
        NotionTokenExchangeResult result = result(null, null, null, null);

        assertThat(result.accessToken()).isEqualTo(ACCESS_TOKEN);
        assertThat(result.tokenType()).isEqualTo("bearer");
        assertThat(result.botId()).isEqualTo("bot-id");
        assertThat(result.workspaceId()).isEqualTo("workspace-id");
        assertThat(result.owner()).isEqualTo(OWNER);
        assertThat(result.supportsRefresh()).isFalse();
    }

    /** refresh token이 실제 값으로 제공됐을 때만 재발급 지원 결과로 판단해야 한다. */
    @Test
    void reportsRefreshSupportWhenRefreshTokenExists() {
        NotionTokenExchangeResult result = result(REFRESH_TOKEN, "workspace", "icon", "template-id");

        assertThat(result.supportsRefresh()).isTrue();
    }

    /** accessToken, tokenType, botId, workspaceId와 owner 누락은 저장 가능한 연결 결과가 아니므로 거부한다. */
    @Test
    void rejectsMissingRequiredValues() {
        assertThatThrownBy(() -> new NotionTokenExchangeResult(
                null, "bearer", null, "bot-id", "workspace-id", null, null, OWNER, null
        )).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionTokenExchangeResult(
                ACCESS_TOKEN, " ", null, "bot-id", "workspace-id", null, null, OWNER, null
        )).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionTokenExchangeResult(
                ACCESS_TOKEN, "bearer", null, "", "workspace-id", null, null, OWNER, null
        )).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionTokenExchangeResult(
                ACCESS_TOKEN, "bearer", null, "bot-id", " ", null, null, OWNER, null
        )).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionTokenExchangeResult(
                ACCESS_TOKEN, "bearer", null, "bot-id", "workspace-id", null, null, null, null
        )).isInstanceOf(NullPointerException.class);
    }

    /** Notion이 명시한 bearer 이외의 token type은 후속 API 인증 계약과 맞지 않으므로 거부한다. */
    @Test
    void rejectsUnsupportedTokenType() {
        assertThatThrownBy(() -> new NotionTokenExchangeResult(
                ACCESS_TOKEN, "mac", null, "bot-id", "workspace-id", null, null, OWNER, null
        )).isInstanceOf(IllegalArgumentException.class);
    }

    /** 디버깅 문자열이 로그에 기록되더라도 access token과 refresh token은 노출되지 않아야 한다. */
    @Test
    void masksTokensInToString() {
        NotionTokenExchangeResult result = result(REFRESH_TOKEN, "workspace", "icon", "template-id");

        assertThat(result.toString())
                .doesNotContain(ACCESS_TOKEN)
                .doesNotContain(REFRESH_TOKEN)
                .contains("accessToken=***")
                .contains("refreshToken=***");
    }

    private NotionTokenExchangeResult result(
            String refreshToken,
            String workspaceName,
            String workspaceIcon,
            String duplicatedTemplateId
    ) {
        return new NotionTokenExchangeResult(
                ACCESS_TOKEN,
                "bearer",
                refreshToken,
                "bot-id",
                "workspace-id",
                workspaceName,
                workspaceIcon,
                OWNER,
                duplicatedTemplateId
        );
    }
}
