package com.sixmen.backend.integration.notion.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Notion 연결 Entity가 암호문과 Workspace 메타데이터만 보관하는지 검증한다. */
class NotionConnectionTest {

    private static final Instant CREATED_AT = Instant.parse("2026-07-22T10:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-07-22T11:00:00Z");

    /** 최초 연결은 활성 상태로 생성되고 평문 token 대신 암호문만 보관해야 한다. */
    @Test
    void createsActiveConnectionWithEncryptedTokens() {
        NotionConnection connection = NotionConnection.create(
                7L, "workspace-1", "워크스페이스", null, "bot-1", "owner-1", "bearer",
                "encrypted-access", null, null, CREATED_AT
        );

        assertThat(connection.getServiceWorkspaceId()).isEqualTo(7L);
        assertThat(connection.getStatus()).isEqualTo(NotionConnectionStatus.ACTIVE);
        assertThat(connection.getAccessTokenCiphertext()).isEqualTo("encrypted-access");
        assertThat(connection.getRefreshTokenCiphertext()).isNull();
        assertThat(connection.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(connection.getUpdatedAt()).isEqualTo(CREATED_AT);
        assertThat(connection.toString()).doesNotContain("encrypted-access");
    }

    /** 재연결은 같은 Entity의 provider 정보와 암호문을 교체하되 최초 생성 시각을 유지해야 한다. */
    @Test
    void reconnectsExistingConnectionWithoutChangingCreationTime() {
        NotionConnection connection = NotionConnection.create(
                7L, "workspace-1", null, null, "bot-1", "owner-1", "bearer",
                "old-access", null, null, CREATED_AT
        );

        connection.reconnect(
                "workspace-2", "새 워크스페이스", "icon", "bot-2", "owner-2", "bearer",
                "new-access", "new-refresh", "template-1", UPDATED_AT
        );

        assertThat(connection.getWorkspaceId()).isEqualTo("workspace-2");
        assertThat(connection.getAccessTokenCiphertext()).isEqualTo("new-access");
        assertThat(connection.getRefreshTokenCiphertext()).isEqualTo("new-refresh");
        assertThat(connection.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(connection.getUpdatedAt()).isEqualTo(UPDATED_AT);
    }

    /** 갱신 불가능한 연결은 재인증 필요 상태로 바뀌고 재연결 성공 시 다시 활성화되어야 한다. */
    @Test
    void transitionsBetweenReauthenticationAndActiveStates() {
        NotionConnection connection = connection();

        connection.markReauthenticationRequired(UPDATED_AT);
        assertThat(connection.requiresReauthentication()).isTrue();

        connection.reconnect("workspace", null, null, "bot", "owner", "bearer",
                "new-access", "new-refresh", null, UPDATED_AT.plusSeconds(1));
        assertThat(connection.getStatus()).isEqualTo(NotionConnectionStatus.ACTIVE);
    }

    @Test
    void transitionsActiveConnectionThroughRecoverableDisconnectStates() {
        NotionConnection connection = connection();

        connection.beginDisconnect(UPDATED_AT);
        assertThat(connection.getStatus()).isEqualTo(NotionConnectionStatus.DISCONNECTING);
        assertThat(connection.isAvailableForUse()).isFalse();

        connection.markRevoked(UPDATED_AT.plusSeconds(1));

        assertThat(connection.getStatus()).isEqualTo(NotionConnectionStatus.REVOKED_PENDING_DELETE);
        assertThat(connection.isAvailableForUse()).isFalse();
    }

    @Test
    void rejectsReconnectWhileDisconnecting() {
        NotionConnection connection = connection();
        connection.beginDisconnect(UPDATED_AT);

        assertThatThrownBy(() -> reconnect(connection))
                .isInstanceOf(IllegalStateException.class);
        assertThat(connection.getStatus()).isEqualTo(NotionConnectionStatus.DISCONNECTING);
    }

    @Test
    void rejectsReconnectWhileRevokedPendingDelete() {
        NotionConnection connection = connection();
        connection.beginDisconnect(UPDATED_AT);
        connection.markRevoked(UPDATED_AT.plusSeconds(1));

        assertThatThrownBy(() -> reconnect(connection))
                .isInstanceOf(IllegalStateException.class);
        assertThat(connection.getStatus()).isEqualTo(NotionConnectionStatus.REVOKED_PENDING_DELETE);
    }

    /** refresh 성공은 Workspace 메타데이터를 건드리지 않고 token 암호문과 수정 시각만 교체해야 한다. */
    @Test
    void appliesRefreshedTokenCiphertexts() {
        NotionConnection connection = connection();

        connection.applyRefreshedTokens("bearer", "new-access", "new-refresh", UPDATED_AT);

        assertThat(connection.getAccessTokenCiphertext()).isEqualTo("new-access");
        assertThat(connection.getRefreshTokenCiphertext()).isEqualTo("new-refresh");
        assertThat(connection.getUpdatedAt()).isEqualTo(UPDATED_AT);
    }

    /** 상태 전환 테스트가 공유하는 정상 연결을 만든다. */
    private NotionConnection connection() {
        return NotionConnection.create(7L, "workspace", null, null, "bot", "owner", "bearer",
                "old-access", "old-refresh", null, CREATED_AT);
    }

    private void reconnect(NotionConnection connection) {
        connection.reconnect("workspace", null, null, "bot", "owner", "bearer",
                "new-access", "new-refresh", null, UPDATED_AT.plusSeconds(2));
    }
}
