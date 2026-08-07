package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.exception.SetupTicketInvalidException;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class GitLabSetupAuthorizationServiceTest {

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private OAuthTokenCipher cipher;

    @InjectMocks
    private GitLabSetupAuthorizationService service;

    @Test
    @DisplayName("store 호출 시 userId와 암호화된 access token을 함께 저장한다")
    void store_savesUserIdAndEncryptedAccessTokenTogether() {
        when(redis.opsForValue()).thenReturn(valueOperations);

        service.store("ticket", 10L, "encrypted-value");

        verify(valueOperations).set(org.mockito.ArgumentMatchers.eq(GitLabSetupAuthorizationService.keyFor("ticket")),
                org.mockito.ArgumentMatchers.eq("10:encrypted-value"),
                org.mockito.ArgumentMatchers.eq(java.time.Duration.ofMinutes(5)));
    }

    @Test
    @DisplayName("ticket 소유자는 복호화된 access token을 조회하고 ticket은 유지된다")
    void accessTokenFor_ownerReadsDecryptedTokenAndKeepsTicket() {
        when(redis.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(GitLabSetupAuthorizationService.keyFor("ticket"))).thenReturn("10:encrypted-value");
        when(cipher.decrypt("encrypted-value")).thenReturn("gitlab-access-token");

        String result = service.accessTokenFor(10L, "ticket");

        assertThat(result).isEqualTo("gitlab-access-token");
        verify(redis, org.mockito.Mockito.never()).delete(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    @DisplayName("다른 사용자가 ticket으로 조회하면 SetupTicketInvalidException을 던진다")
    void ticket_forAnotherUserIsRejected() {
        when(redis.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(GitLabSetupAuthorizationService.keyFor("ticket"))).thenReturn("10:encrypted-value");

        assertThatThrownBy(() -> service.accessTokenFor(11L, "ticket"))
                .isInstanceOf(SetupTicketInvalidException.class);
    }

    @Test
    @DisplayName("존재하지 않거나 만료된 ticket은 SetupTicketInvalidException을 던진다")
    void accessTokenFor_missingOrExpiredTicket_throwsInvalidToken() {
        when(redis.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(GitLabSetupAuthorizationService.keyFor("ticket"))).thenReturn(null);

        assertThatThrownBy(() -> service.accessTokenFor(10L, "ticket"))
                .isInstanceOf(SetupTicketInvalidException.class);
    }

    @Test
    @DisplayName("invalidate 호출 시 저장된 ticket을 삭제한다")
    void invalidate_deletesStoredTicket() {
        service.invalidate("ticket");

        verify(redis).delete(GitLabSetupAuthorizationService.keyFor("ticket"));
    }

    @Test
    @DisplayName("consumeAccessToken은 복호화된 access token을 반환하고 ticket을 즉시 삭제한다")
    void consumeAccessToken_returnsDecryptedTokenAndDeletesTicket() {
        when(redis.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(GitLabSetupAuthorizationService.keyFor("ticket"))).thenReturn("10:encrypted-value");
        when(cipher.decrypt("encrypted-value")).thenReturn("gitlab-access-token");

        String result = service.consumeAccessToken(10L, "ticket");

        assertThat(result).isEqualTo("gitlab-access-token");
        verify(redis).delete(GitLabSetupAuthorizationService.keyFor("ticket"));
    }

    @Test
    @DisplayName("consumeAccessToken은 다른 사용자의 ticket이면 SetupTicketInvalidException을 던지고 삭제하지 않는다")
    void consumeAccessToken_forAnotherUser_throwsWithoutDeleting() {
        when(redis.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(GitLabSetupAuthorizationService.keyFor("ticket"))).thenReturn("10:encrypted-value");

        assertThatThrownBy(() -> service.consumeAccessToken(11L, "ticket"))
                .isInstanceOf(SetupTicketInvalidException.class);

        verify(redis, org.mockito.Mockito.never()).delete(org.mockito.ArgumentMatchers.anyString());
    }
}
