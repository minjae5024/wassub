package com.sixmen.backend.integration.notion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.domain.NotionConnectionStatus;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotionConnectionQueryServiceTest {

    private static final Instant CONNECTED_AT = Instant.parse("2026-07-24T10:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-07-24T11:00:00Z");

    @Mock
    private NotionConnectionRepository repository;

    private NotionConnectionQueryService service;

    @BeforeEach
    void setUp() {
        service = new NotionConnectionQueryService(repository);
    }

    @Test
    void returnsNotConnectedInfoWhenNoConnectionExists() {
        when(repository.findByServiceWorkspaceId(7L)).thenReturn(Optional.empty());

        NotionConnectionInfo result = service.getConnection(7L);

        assertThat(result.connected()).isFalse();
        assertThat(result.status()).isNull();
        assertThat(result.workspaceId()).isNull();
        assertThat(result.workspaceName()).isNull();
        assertThat(result.workspaceIcon()).isNull();
        assertThat(result.connectedAt()).isNull();
        assertThat(result.updatedAt()).isNull();
        verify(repository).findByServiceWorkspaceId(7L);
    }

    @Test
    void returnsActiveConnectionInfo() {
        NotionConnection connection = connection();
        when(repository.findByServiceWorkspaceId(7L)).thenReturn(Optional.of(connection));

        NotionConnectionInfo result = service.getConnection(7L);

        assertThat(result.connected()).isTrue();
        assertThat(result.status()).isEqualTo(NotionConnectionStatus.ACTIVE);
        assertThat(result.workspaceId()).isEqualTo("workspace-id");
        assertThat(result.workspaceName()).isEqualTo("Workspace");
        assertThat(result.workspaceIcon()).isEqualTo("https://example.com/icon.png");
        assertThat(result.connectedAt()).isEqualTo(CONNECTED_AT);
        assertThat(result.updatedAt()).isEqualTo(CONNECTED_AT);
    }

    @Test
    void returnsReauthenticationRequiredConnectionInfo() {
        NotionConnection connection = connection();
        connection.markReauthenticationRequired(UPDATED_AT);
        when(repository.findByServiceWorkspaceId(7L)).thenReturn(Optional.of(connection));

        NotionConnectionInfo result = service.getConnection(7L);

        assertThat(result.connected()).isTrue();
        assertThat(result.status()).isEqualTo(NotionConnectionStatus.REAUTH_REQUIRED);
        assertThat(result.updatedAt()).isEqualTo(UPDATED_AT);
    }

    @Test
    void rejectsNullOrNonPositiveServiceUserId() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.getConnection(null));
        assertThatIllegalArgumentException().isThrownBy(() -> service.getConnection(0L));
        assertThatIllegalArgumentException().isThrownBy(() -> service.getConnection(-1L));

        verifyNoInteractions(repository);
    }

    private NotionConnection connection() {
        return NotionConnection.create(
                7L,
                "workspace-id",
                "Workspace",
                "https://example.com/icon.png",
                "bot-id",
                "owner-id",
                "bearer",
                "encrypted-access-token",
                "encrypted-refresh-token",
                null,
                CONNECTED_AT
        );
    }
}
