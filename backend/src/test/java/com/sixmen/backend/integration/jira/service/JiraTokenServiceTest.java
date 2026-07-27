package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.jira.client.JiraAuthClient;
import com.sixmen.backend.integration.jira.client.dto.JiraTokenResponse;
import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import com.sixmen.backend.integration.jira.exception.JiraNotConnectedException;
import com.sixmen.backend.integration.jira.repository.JiraConnectionDetailRepository;
import com.sixmen.backend.integration.oauth.ExternalOAuthToken;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

/**
 * A2 — access token 제공과 갱신.
 *
 * <p>가장 중요한 검증은 <b>회전식 refresh token 덮어쓰기</b>다. 이 처리가 빠지면 다음 갱신이
 * 실패해 연동이 조용히 끊긴다(위젯-구현-계획 §4.7).
 *
 * <p>암호화는 이 테스트의 관심사가 아니므로 {@code enc:} 접두사를 붙이는 가짜 동작으로 바꿔
 * 어떤 값이 저장됐는지 단언에서 바로 읽히게 한다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JiraTokenServiceTest {

    private static final Long USER_ID = 1L;

    @Mock
    private ExternalOAuthTokenRepository tokenRepository;
    @Mock
    private JiraConnectionDetailRepository detailRepository;
    @Mock
    private JiraAuthClient authClient;
    @Mock
    private OAuthTokenCipher tokenCipher;

    private JiraTokenService tokenService;

    @BeforeEach
    void setUp() {
        tokenService = new JiraTokenService(tokenRepository, detailRepository, authClient, tokenCipher);

        when(tokenCipher.encrypt(any())).thenAnswer(invocation -> {
            String plain = invocation.getArgument(0);
            return plain == null ? null : "enc:" + plain;
        });
        when(tokenCipher.decrypt(any())).thenAnswer(invocation -> {
            String encoded = invocation.getArgument(0);
            return encoded == null ? null : encoded.substring("enc:".length());
        });

        // cloudId·siteUrl은 이제 Jira 전용 상세에서 온다.
        when(detailRepository.findByOwnerId(USER_ID)).thenReturn(Optional.of(
                JiraConnectionDetail.builder()
                        .ownerId(USER_ID)
                        .cloudId("cloud-1")
                        .siteUrl("https://example.atlassian.net")
                        .build()));
    }

    private ExternalOAuthToken connection(Instant expiresAt, String refreshTokenEnc) {
        return ExternalOAuthToken.of(
                USER_ID, "JIRA", null, "enc:old-access", refreshTokenEnc,
                "Bearer", "read:jira-work", expiresAt);
    }

    private void given(ExternalOAuthToken connection) {
        when(tokenRepository.findByUserIdAndProvider(USER_ID, "JIRA"))
                .thenReturn(Optional.ofNullable(connection));
        when(tokenRepository.findByUserIdAndProviderForUpdate(USER_ID, "JIRA"))
                .thenReturn(Optional.ofNullable(connection));
    }

    @Test
    @DisplayName("만료가 멀면 갱신하지 않고 저장된 토큰을 그대로 쓴다")
    void doesNotRefreshWhenTokenIsStillValid() {
        given(connection(Instant.now().plus(1, ChronoUnit.HOURS), "enc:refresh-1"));

        JiraAccessContext context = tokenService.accessContext(USER_ID);

        assertThat(context.accessToken()).isEqualTo("old-access");
        assertThat(context.cloudId()).isEqualTo("cloud-1");
        assertThat(context.siteUrl()).isEqualTo("https://example.atlassian.net");
        verify(authClient, never()).refresh(anyString());
    }

    @Test
    @DisplayName("만료가 임박하면 갱신하고 새 access token을 돌려준다")
    void refreshesWhenTokenIsExpiring() {
        // 여유 시간(2분) 안쪽이라 갱신 대상이다.
        given(connection(Instant.now().plus(30, ChronoUnit.SECONDS), "enc:refresh-1"));
        when(authClient.refresh("refresh-1"))
                .thenReturn(new JiraTokenResponse("new-access", "new-refresh", 3600L, null, "Bearer"));

        JiraAccessContext context = tokenService.accessContext(USER_ID);

        assertThat(context.accessToken()).isEqualTo("new-access");
        verify(authClient).refresh("refresh-1");
    }

    @Test
    @DisplayName("★ 갱신 응답의 새 refresh token으로 반드시 덮어쓴다 (회전식)")
    void overwritesRotatedRefreshToken() {
        ExternalOAuthToken connection = connection(Instant.now().plus(30, ChronoUnit.SECONDS), "enc:refresh-1");
        given(connection);
        when(authClient.refresh("refresh-1"))
                .thenReturn(new JiraTokenResponse("new-access", "rotated-refresh", 3600L, null, "Bearer"));

        tokenService.accessContext(USER_ID);

        // 이 단언이 깨지면 다음 갱신이 실패해 연동이 조용히 끊긴다.
        assertThat(connection.getEncryptedRefreshToken()).isEqualTo("enc:rotated-refresh");
        assertThat(connection.getEncryptedAccessToken()).isEqualTo("enc:new-access");
        assertThat(connection.getExpiresAt()).isAfter(Instant.now().plus(59, ChronoUnit.MINUTES));
    }

    @Test
    @DisplayName("갱신 응답에 refresh token이 없으면 기존 값을 유지한다")
    void keepsExistingRefreshTokenWhenResponseOmitsIt() {
        ExternalOAuthToken connection = connection(Instant.now().plus(30, ChronoUnit.SECONDS), "enc:refresh-1");
        given(connection);
        when(authClient.refresh("refresh-1"))
                .thenReturn(new JiraTokenResponse("new-access", null, 3600L, null, "Bearer"));

        tokenService.accessContext(USER_ID);

        assertThat(connection.getEncryptedRefreshToken()).isEqualTo("enc:refresh-1");
    }

    @Test
    @DisplayName("만료 시각이 없으면 갱신 대상으로 본다")
    void refreshesWhenExpiresAtIsUnknown() {
        given(connection(null, "enc:refresh-1"));
        when(authClient.refresh("refresh-1"))
                .thenReturn(new JiraTokenResponse("new-access", "new-refresh", 3600L, null, "Bearer"));

        tokenService.accessContext(USER_ID);

        verify(authClient).refresh("refresh-1");
    }

    @Test
    @DisplayName("갱신 전에 행을 잠그고 최신 상태를 다시 읽는다 (동시 갱신 방지)")
    void locksRowBeforeRefreshing() {
        ExternalOAuthToken connection = connection(Instant.now().plus(30, ChronoUnit.SECONDS), "enc:refresh-1");
        given(connection);
        when(authClient.refresh("refresh-1"))
                .thenReturn(new JiraTokenResponse("new-access", "new-refresh", 3600L, null, "Bearer"));

        tokenService.accessContext(USER_ID);

        verify(tokenRepository).findByUserIdAndProviderForUpdate(USER_ID, "JIRA");
    }

    @Test
    @DisplayName("refresh token이 없으면 401로 재연동을 요구한다")
    void failsWithUnauthorizedWhenRefreshTokenMissing() {
        given(connection(Instant.now().minus(1, ChronoUnit.HOURS), null));

        assertThatThrownBy(() -> tokenService.accessContext(USER_ID))
                .isInstanceOf(JiraApiException.class)
                .satisfies(e -> assertThat(((JiraApiException) e).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    @DisplayName("미연동 사용자는 404로 응답한다")
    void failsWhenNotConnected() {
        given(null);

        assertThatThrownBy(() -> tokenService.accessContext(USER_ID))
                .isInstanceOf(JiraNotConnectedException.class)
                .hasMessage("Jira 연동이 필요합니다.");
    }

    @Test
    @DisplayName("forceRefresh는 만료 전이라도 갱신한다 (401 재시도 경로)")
    void forceRefreshIgnoresExpiry() {
        given(connection(Instant.now().plus(1, ChronoUnit.HOURS), "enc:refresh-1"));
        when(authClient.refresh("refresh-1"))
                .thenReturn(new JiraTokenResponse("new-access", "new-refresh", 3600L, null, "Bearer"));

        JiraAccessContext context = tokenService.forceRefresh(USER_ID);

        assertThat(context.accessToken()).isEqualTo("new-access");
        verify(authClient).refresh("refresh-1");
    }
}
