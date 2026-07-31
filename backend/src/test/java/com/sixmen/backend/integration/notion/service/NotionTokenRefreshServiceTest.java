package com.sixmen.backend.integration.notion.service;

import static com.sixmen.backend.integration.notion.security.NotionTokenPurpose.ACCESS_TOKEN;
import static com.sixmen.backend.integration.notion.security.NotionTokenPurpose.REFRESH_TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.client.NotionTokenRefreshClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshException;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshFailure;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshResult;
import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 잠금 조회된 연결의 refresh token을 갱신하고 암호문만 Entity에 반영하는 흐름을 검증한다. */
@ExtendWith(MockitoExtension.class)
class NotionTokenRefreshServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-22T12:00:00Z");
    @Mock private NotionConnectionRepository repository;
    @Mock private NotionTokenCipher cipher;
    @Mock private NotionTokenRefreshClient client;
    private NotionTokenRefreshService service;

    @BeforeEach
    void setUp() {
        service = new NotionTokenRefreshService(repository, cipher, client, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /** 정상 갱신은 refresh 평문을 Client 경계에서만 사용하고 새 token 암호문을 연결에 반영해야 한다. */
    @Test
    void refreshesAndRotatesTokens() {
        NotionConnection connection = connection("old-refresh-cipher");
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));
        when(cipher.decrypt("old-refresh-cipher", REFRESH_TOKEN)).thenReturn("old-refresh");
        when(client.refresh("old-refresh"))
                .thenReturn(new NotionTokenRefreshResult("new-access", "bearer", "new-refresh"));
        when(cipher.encrypt("new-access", ACCESS_TOKEN)).thenReturn("new-access-cipher");
        when(cipher.encrypt("new-refresh", REFRESH_TOKEN)).thenReturn("new-refresh-cipher");

        assertThat(service.refresh(7L)).isEqualTo(NotionTokenRefreshOutcome.REFRESHED);
        assertThat(connection.getAccessTokenCiphertext()).isEqualTo("new-access-cipher");
        assertThat(connection.getRefreshTokenCiphertext()).isEqualTo("new-refresh-cipher");
    }

    /** 실패한 access 암호문이 현재 값과 같으면 잠금 안에서 기존 refresh 흐름을 한 번 수행해야 한다. */
    @Test
    void refreshesWhenRejectedAccessCiphertextIsStillCurrent() {
        NotionConnection connection = connection("old-refresh-cipher");
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));
        when(cipher.decrypt("old-refresh-cipher", REFRESH_TOKEN)).thenReturn("old-refresh");
        when(client.refresh("old-refresh"))
                .thenReturn(new NotionTokenRefreshResult("new-access", "bearer", null));
        when(cipher.encrypt("new-access", ACCESS_TOKEN)).thenReturn("new-access-cipher");

        assertThat(service.refreshIfUnchanged(7L, "access-cipher"))
                .isEqualTo(NotionTokenRefreshOutcome.REFRESHED);
        assertThat(connection.getAccessTokenCiphertext()).isEqualTo("new-access-cipher");
    }

    /** 잠금 후 access 암호문이 달라졌으면 다른 요청의 갱신을 재사용하고 token 처리와 Entity 변경을 건너뛴다. */
    @Test
    void skipsRefreshWhenAnotherRequestAlreadyRotatedAccessToken() {
        NotionConnection connection = connection("old-refresh-cipher");
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));

        assertThat(service.refreshIfUnchanged(7L, "rejected-access-cipher"))
                .isEqualTo(NotionTokenRefreshOutcome.ALREADY_REFRESHED);
        assertThat(connection.getAccessTokenCiphertext()).isEqualTo("access-cipher");
        assertThat(connection.getRefreshTokenCiphertext()).isEqualTo("old-refresh-cipher");
        assertThat(connection.requiresReauthentication()).isFalse();
        verifyNoInteractions(cipher, client);
        verify(repository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    /** 비교할 실패 암호문이 없으면 잠금 조회 전에 입력을 거부해야 한다. */
    @Test
    void rejectsMissingRejectedCiphertextBeforeLockedLookup() {
        assertThatThrownBy(() -> service.refreshIfUnchanged(7L, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.refreshIfUnchanged(7L, " "))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository, cipher, client);
    }

    /** refresh token이 없는 연결은 외부 호출 없이 재인증 필요 상태로 전환해야 한다. */
    @Test
    void marksReauthenticationWhenRefreshTokenIsMissing() {
        NotionConnection connection = connection(null);
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));

        assertThat(service.refresh(7L)).isEqualTo(NotionTokenRefreshOutcome.REAUTH_REQUIRED);
        assertThat(connection.requiresReauthentication()).isTrue();
        verify(client, never()).refresh(org.mockito.ArgumentMatchers.anyString());
    }

    /** provider가 refresh token을 회전하지 않으면 사용 가능한 기존 암호문을 덮어쓰지 않는다. */
    @Test
    void retainsExistingRefreshCiphertextWhenProviderDoesNotRotateToken() {
        NotionConnection connection = connection("old-refresh-cipher");
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));
        when(cipher.decrypt("old-refresh-cipher", REFRESH_TOKEN)).thenReturn("old-refresh");
        when(client.refresh("old-refresh"))
                .thenReturn(new NotionTokenRefreshResult("new-access", "bearer", null));
        when(cipher.encrypt("new-access", ACCESS_TOKEN)).thenReturn("new-access-cipher");

        assertThat(service.refresh(7L)).isEqualTo(NotionTokenRefreshOutcome.REFRESHED);
        assertThat(connection.getRefreshTokenCiphertext()).isEqualTo("old-refresh-cipher");
        verify(cipher, never()).encrypt(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq(REFRESH_TOKEN));
    }

    /** refresh token이 provider에서 거부되면 반복 호출을 막기 위해 재인증 필요 상태로 전환한다. */
    @Test
    void marksReauthenticationWhenProviderRejectsRefreshToken() {
        NotionConnection connection = connection("old-refresh-cipher");
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));
        when(cipher.decrypt("old-refresh-cipher", REFRESH_TOKEN)).thenReturn("old-refresh");
        when(client.refresh("old-refresh")).thenThrow(new NotionTokenRefreshException(
                NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED));

        assertThat(service.refresh(7L)).isEqualTo(NotionTokenRefreshOutcome.REAUTH_REQUIRED);
        assertThat(connection.requiresReauthentication()).isTrue();
    }

    /** 일시적인 provider 장애는 재연결을 요구하지 않으므로 상태를 유지하고 상위 호출자에게 전달한다. */
    @Test
    void preservesActiveStatusForTemporaryProviderFailure() {
        NotionConnection connection = connection("old-refresh-cipher");
        NotionTokenRefreshException failure = new NotionTokenRefreshException(
                NotionTokenRefreshFailure.PROVIDER_UNAVAILABLE);
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));
        when(cipher.decrypt("old-refresh-cipher", REFRESH_TOKEN)).thenReturn("old-refresh");
        when(client.refresh("old-refresh")).thenThrow(failure);

        assertThatThrownBy(() -> service.refresh(7L)).isSameAs(failure);
        assertThat(connection.requiresReauthentication()).isFalse();
    }

    /** 연결이 없거나 이미 재인증 대상이면 외부 API를 다시 호출하지 않는다. */
    @Test
    void skipsProviderCallWhenConnectionCannotBeRefreshed() {
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.empty());

        assertThat(service.refresh(7L)).isEqualTo(NotionTokenRefreshOutcome.REAUTH_REQUIRED);
        verify(client, never()).refresh(org.mockito.ArgumentMatchers.anyString());
    }

    /** 저장된 refresh 암호문을 복호화할 수 없으면 사용할 token이 없으므로 재연결 대상으로 전환한다. */
    @Test
    void marksReauthenticationWhenStoredRefreshTokenCannotBeDecrypted() {
        NotionConnection connection = connection("invalid-refresh-cipher");
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));
        when(cipher.decrypt("invalid-refresh-cipher", REFRESH_TOKEN))
                .thenThrow(new IllegalArgumentException("invalid ciphertext"));

        assertThat(service.refresh(7L)).isEqualTo(NotionTokenRefreshOutcome.REAUTH_REQUIRED);
        assertThat(connection.requiresReauthentication()).isTrue();
        verify(client, never()).refresh(org.mockito.ArgumentMatchers.anyString());
    }

    /** 새 token 암호화 실패는 재연결 문제가 아니므로 상태를 바꾸지 않고 트랜잭션 실패로 전달한다. */
    @Test
    void doesNotMisclassifyEncryptionFailureAsReauthentication() {
        NotionConnection connection = connection("old-refresh-cipher");
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.of(connection));
        when(cipher.decrypt("old-refresh-cipher", REFRESH_TOKEN)).thenReturn("old-refresh");
        when(client.refresh("old-refresh"))
                .thenReturn(new NotionTokenRefreshResult("new-access", "bearer", null));
        when(cipher.encrypt("new-access", ACCESS_TOKEN))
                .thenThrow(new IllegalArgumentException("encryption failure"));

        assertThatThrownBy(() -> service.refresh(7L)).isInstanceOf(IllegalArgumentException.class);
        assertThat(connection.requiresReauthentication()).isFalse();
    }

    private NotionConnection connection(String refreshCiphertext) {
        return NotionConnection.create(7L, "workspace", null, null, "bot", "owner", "bearer",
                "access-cipher", refreshCiphertext, null, NOW.minusSeconds(60));
    }
}
