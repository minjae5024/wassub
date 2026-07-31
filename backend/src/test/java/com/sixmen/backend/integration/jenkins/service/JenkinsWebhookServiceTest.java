package com.sixmen.backend.integration.jenkins.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnectionStatus;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.integration.oauth.OAuthTokenException;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Webhook 수신 경로는 JWT 없이 열려 있으므로 경로 토큰 비교가 유일한 방어선이다.
 * 실패 분기를 빠뜨리면 인증 없는 공개 엔드포인트가 된다.
 */
@ExtendWith(MockitoExtension.class)
class JenkinsWebhookServiceTest {

    private static final Long WORKSPACE_ID = 1L;
    private static final String SECRET = "correct-webhook-secret";
    /** DB에는 이 값이 저장돼 있다고 가정한다 — 실제 AES-GCM 출력 형식은 아니고, cipher를 mock하므로 임의 문자열이면 된다. */
    private static final String ENCRYPTED_SECRET = "encrypted:" + SECRET;
    private static final String PAYLOAD = "{\"name\":\"be-ci\",\"build\":{\"phase\":\"FINALIZED\"}}";

    @Mock
    private JenkinsConnectionRepository repository;

    @Mock
    private OAuthTokenCipher cipher;

    @InjectMocks
    private JenkinsWebhookService service;

    private JenkinsConnection connection() {
        return JenkinsConnection.builder()
                .workspaceId(WORKSPACE_ID)
                .jenkinsUrl("https://jenkins.example.com")
                .jenkinsUsername("admin")
                .encryptedApiKey("encrypted-key")
                .webhookSecret(ENCRYPTED_SECRET)
                .jenkinsCredentialId("ssafy-dashboard-1")
                .connectionStatus(JenkinsConnectionStatus.ACTIVE)
                .build();
    }

    /** 토큰이 비어있지 않은 케이스에서만 실제로 호출된다 — 빈 토큰은 복호화 전에 걸러진다. */
    private void stubDecryptSucceeds() {
        lenient().when(cipher.decrypt(ENCRYPTED_SECRET)).thenReturn(SECRET);
    }

    private void assertUnauthorized(String receivedToken) {
        assertThatThrownBy(() -> service.receive(WORKSPACE_ID, receivedToken, PAYLOAD))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("경로 토큰이 일치하면 수신에 성공한다")
    void receive_withValidToken_succeeds() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        stubDecryptSucceeds();

        assertThatCode(() -> service.receive(WORKSPACE_ID, SECRET, PAYLOAD))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("경로 토큰이 다르면 401로 거부한다")
    void receive_withWrongToken_rejects() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        stubDecryptSucceeds();

        assertUnauthorized("wrong-secret");
    }

    @Test
    @DisplayName("토큰이 비어 있으면 401로 거부한다")
    void receive_withBlankToken_rejects() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));

        assertUnauthorized("   ");
    }

    @Test
    @DisplayName("토큰이 올바른 값의 접두사이기만 해도 거부한다")
    void receive_withTruncatedToken_rejects() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        stubDecryptSucceeds();

        assertUnauthorized(SECRET.substring(0, SECRET.length() - 1));
    }

    @Test
    @DisplayName("옛 Bearer 헤더 형식을 경로에 넣어도 거부한다 — 헤더 방식은 폐기됐다")
    void receive_withLegacyBearerValue_rejects() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        stubDecryptSucceeds();

        assertUnauthorized("Bearer " + SECRET);
    }

    @Test
    @DisplayName("연동이 없는 워크스페이스는 404가 아니라 401로 응답해 존재 여부를 노출하지 않는다")
    void receive_whenWorkspaceNotConnected_rejectsWithUnauthorized() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.empty());

        assertUnauthorized(SECRET);
    }

    @Test
    @DisplayName("저장된 secret 복호화가 실패하면 401로 거부한다")
    void receive_whenDecryptionFails_rejectsWithUnauthorized() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        when(cipher.decrypt(ENCRYPTED_SECRET)).thenThrow(new OAuthTokenException("복호화 실패", new RuntimeException()));

        assertUnauthorized(SECRET);
    }
}
