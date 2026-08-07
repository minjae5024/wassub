package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Notion users/me 응답을 안전한 내부 Bot 모델로 변환하는 규칙을 검증한다. */
class NotionBotUserTest {

    /** 필수 bot 식별 정보가 있으면 nullable 화면 표시 정보는 null로 보존해야 한다. */
    @Test
    void acceptsNullableDisplayFields() {
        NotionBotUser botUser = new NotionBotUser("bot-id", "user", "bot", null, null, null, null);

        assertThat(botUser.id()).isEqualTo("bot-id");
        assertThat(botUser.name()).isNull();
        assertThat(botUser.avatarUrl()).isNull();
        assertThat(botUser.workspaceId()).isNull();
        assertThat(botUser.workspaceName()).isNull();
    }

    /** Notion user object가 아니면 연결된 bot으로 신뢰할 수 없으므로 거부해야 한다. */
    @Test
    void rejectsNonUserObject() {
        assertThatThrownBy(() -> new NotionBotUser("bot-id", "database", "bot", null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("object");
    }

    /** user라도 type이 bot이 아니면 현재 integration 주체가 아니므로 거부해야 한다. */
    @Test
    void rejectsNonBotType() {
        assertThatThrownBy(() -> new NotionBotUser("bot-id", "user", "person", null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("type");
    }

    /** 필수 id가 없으면 후속 연결 진단 결과를 식별할 수 없으므로 거부해야 한다. */
    @Test
    void rejectsMissingId() {
        assertThatThrownBy(() -> new NotionBotUser(" ", "user", "bot", null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("id");
    }
}
