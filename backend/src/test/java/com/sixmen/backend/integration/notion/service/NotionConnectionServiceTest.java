package com.sixmen.backend.integration.notion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.client.NotionOwnerInfo;
import com.sixmen.backend.integration.notion.client.NotionTokenExchangeResult;
import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import com.sixmen.backend.integration.notion.security.NotionTokenPurpose;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** token 평문이 암호화 경계를 지난 뒤 하나의 사용자 연결로 저장되는 흐름을 검증한다. */
@ExtendWith(MockitoExtension.class)
class NotionConnectionServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-22T12:00:00Z");

    @Mock
    private NotionConnectionRepository repository;
    @Mock
    private NotionTokenCipher tokenCipher;

    private NotionConnectionService service;

    /** 모든 테스트가 같은 시각을 사용하도록 고정 Clock으로 Service를 생성한다. */
    @BeforeEach
    void setUp() {
        service = new NotionConnectionService(repository, tokenCipher, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /** 최초 연결은 access·refresh 목적을 구분해 암호화하고 신규 Entity를 저장해야 한다. */
    @Test
    void createsConnectionWithPurposeBoundCiphertexts() {
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.empty());
        when(tokenCipher.encrypt("access-token", NotionTokenPurpose.ACCESS_TOKEN)).thenReturn("encrypted-access");
        when(tokenCipher.encrypt("refresh-token", NotionTokenPurpose.REFRESH_TOKEN)).thenReturn("encrypted-refresh");
        when(repository.save(any(NotionConnection.class))).thenAnswer(invocation -> invocation.getArgument(0));

        NotionConnection saved = service.saveOrUpdate(7L, tokenResult("refresh-token"));

        assertThat(saved.getAccessTokenCiphertext()).isEqualTo("encrypted-access");
        assertThat(saved.getRefreshTokenCiphertext()).isEqualTo("encrypted-refresh");
        InOrder order = inOrder(tokenCipher, repository);
        order.verify(tokenCipher).encrypt("access-token", NotionTokenPurpose.ACCESS_TOKEN);
        order.verify(tokenCipher).encrypt("refresh-token", NotionTokenPurpose.REFRESH_TOKEN);
        order.verify(repository).findByServiceWorkspaceIdForUpdate(7L);
        order.verify(repository).save(any(NotionConnection.class));
    }

    /** refresh token이 없는 응답은 null을 그대로 저장하고 refresh 암호화를 호출하지 않아야 한다. */
    @Test
    void storesNullWhenProviderDoesNotIssueRefreshToken() {
        when(repository.findByServiceWorkspaceIdForUpdate(7L)).thenReturn(Optional.empty());
        when(tokenCipher.encrypt("access-token", NotionTokenPurpose.ACCESS_TOKEN)).thenReturn("encrypted-access");
        when(repository.save(any(NotionConnection.class))).thenAnswer(invocation -> invocation.getArgument(0));

        NotionConnection saved = service.saveOrUpdate(7L, tokenResult(null));

        assertThat(saved.getRefreshTokenCiphertext()).isNull();
        verify(tokenCipher, never()).encrypt(any(), org.mockito.ArgumentMatchers.eq(NotionTokenPurpose.REFRESH_TOKEN));
    }

    /** 암호화 실패는 token 원문을 제거한 저장 전용 예외로 변환하고 Repository를 호출하지 않아야 한다. */
    @Test
    void hidesPlaintextWhenEncryptionFails() {
        when(tokenCipher.encrypt("access-token", NotionTokenPurpose.ACCESS_TOKEN))
                .thenThrow(new IllegalArgumentException("access-token"));

        assertThatThrownBy(() -> service.saveOrUpdate(7L, tokenResult(null)))
                .isInstanceOf(NotionConnectionSaveException.class)
                .hasMessageNotContaining("access-token");
        verify(repository, never()).save(any());
    }

    /** 테스트마다 동일한 필수 provider 응답을 만들고 refresh token 유무만 바꾼다. */
    private NotionTokenExchangeResult tokenResult(String refreshToken) {
        return new NotionTokenExchangeResult(
                "access-token", "bearer", refreshToken, "bot-1", "workspace-1", "워크스페이스", null,
                new NotionOwnerInfo("user", "owner-1"), null
        );
    }
}
