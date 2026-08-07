package com.sixmen.backend.integration.notion.service;

import static com.sixmen.backend.integration.notion.security.NotionTokenPurpose.ACCESS_TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 저장된 access token을 provider 호출용 snapshot으로 복원하는 보안 경계를 검증한다. */
@ExtendWith(MockitoExtension.class)
class NotionAccessTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-23T12:00:00Z");
    private static final String SAFE_MESSAGE = "Notion 연결을 사용할 수 없습니다.";

    @Mock private NotionConnectionRepository repository;
    @Mock private NotionTokenCipher cipher;
    private NotionAccessTokenService service;

    @BeforeEach
    void setUp() {
        service = new NotionAccessTokenService(repository, cipher);
    }

    /** ACTIVE 연결은 ACCESS_TOKEN 목적으로만 복호화하고 원래 암호문과 함께 snapshot을 반환해야 한다. */
    @Test
    void loadsActiveConnectionAccessToken() {
        NotionConnection connection = activeConnection();
        when(repository.findByServiceWorkspaceId(7L)).thenReturn(Optional.of(connection));
        when(cipher.decrypt("access-ciphertext", ACCESS_TOKEN)).thenReturn("plain-access-token");

        NotionAccessTokenSnapshot snapshot = service.load(7L);

        assertThat(snapshot.accessToken()).isEqualTo("plain-access-token");
        assertThat(snapshot.accessTokenCiphertext()).isEqualTo("access-ciphertext");
        verify(repository).findByServiceWorkspaceId(7L);
        verify(cipher).decrypt("access-ciphertext", ACCESS_TOKEN);
    }

    /** 잘못된 사용자 식별자는 Repository 조회 전에 거부해 다른 사용자의 연결 조회 가능성을 막아야 한다. */
    @Test
    void rejectsNonPositiveServiceUserIdBeforeLookup() {
        assertThatThrownBy(() -> service.load(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.load(0L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.load(-1L)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository, cipher);
    }

    /** 연결이 없으면 내부 조회 결과를 노출하지 않는 동일한 안전 예외로 축약해야 한다. */
    @Test
    void rejectsMissingConnectionWithSafeException() {
        when(repository.findByServiceWorkspaceId(7L)).thenReturn(Optional.empty());

        assertSafeUnavailable(() -> service.load(7L));
        verifyNoInteractions(cipher);
    }

    /** 재인증 필요 연결은 저장된 access token을 복호화하거나 재사용하지 않아야 한다. */
    @Test
    void rejectsConnectionRequiringReauthentication() {
        NotionConnection connection = activeConnection();
        connection.markReauthenticationRequired(NOW);
        when(repository.findByServiceWorkspaceId(7L)).thenReturn(Optional.of(connection));

        assertSafeUnavailable(() -> service.load(7L));
        verifyNoInteractions(cipher);
    }

    @Test
    void rejectsConnectionBeingDisconnected() {
        NotionConnection connection = activeConnection();
        connection.beginDisconnect(NOW);
        when(repository.findByServiceWorkspaceId(7L)).thenReturn(Optional.of(connection));

        assertSafeUnavailable(() -> service.load(7L));

        verifyNoInteractions(cipher);
    }

    /** 저장 암호문 복호화 실패는 암호문이나 하위 원인을 노출하지 않는 안전 예외로 변환해야 한다. */
    @Test
    void hidesStoredTokenWhenDecryptionFails() {
        NotionConnection connection = activeConnection();
        when(repository.findByServiceWorkspaceId(7L)).thenReturn(Optional.of(connection));
        when(cipher.decrypt("access-ciphertext", ACCESS_TOKEN))
                .thenThrow(new IllegalArgumentException("access-ciphertext"));

        assertSafeUnavailable(() -> service.load(7L));
    }

    private void assertSafeUnavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable invocation) {
        assertThatThrownBy(invocation)
                .isInstanceOf(NotionConnectionUnavailableException.class)
                .hasMessage(SAFE_MESSAGE)
                .hasMessageNotContaining("access-ciphertext");
    }

    private NotionConnection activeConnection() {
        return NotionConnection.create(7L, "workspace", null, null, "bot", "owner", "bearer",
                "access-ciphertext", "refresh-ciphertext", null, NOW.minusSeconds(60));
    }
}
