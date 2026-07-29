package com.sixmen.backend.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.InvalidTokenException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;

@ExtendWith(MockitoExtension.class)
class OAuthLoginCodeServiceTest {

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private OAuthLoginCodeService service;

    @Test
    @DisplayName("consume은 issue가 만든 것과 같은 hash key를 반환 전에 삭제한다")
    void consume_deletesTheSameHashedKeyBeforeReturningUserId() {
        when(redis.opsForValue()).thenReturn(valueOperations);
        String code = service.issue(7L);
        String key = OAuthLoginCodeService.keyFor(code);
        when(redis.execute(any(DefaultRedisScript.class), eq(List.of(key)))).thenReturn("7");

        assertThat(service.consume(code)).isEqualTo(7L);
        verify(redis).execute(any(DefaultRedisScript.class), eq(List.of(key)));
    }

    @Test
    @DisplayName("존재하지 않거나 이미 소비된 code는 InvalidTokenException을 던진다")
    void consume_missingOrAlreadyConsumedCode_throwsInvalidToken() {
        when(redis.execute(any(DefaultRedisScript.class), anyList())).thenReturn(null);

        assertThatThrownBy(() -> service.consume("used-code"))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    @DisplayName("숫자가 아닌 저장값은 InvalidTokenException을 던진다")
    void consume_nonNumericValue_throwsInvalidToken() {
        when(redis.execute(any(DefaultRedisScript.class), anyList())).thenReturn("not-a-number");

        assertThatThrownBy(() -> service.consume("some-code"))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    @DisplayName("빈 code는 InvalidTokenException을 던진다")
    void consume_blankCode_throwsInvalidToken() {
        assertThatThrownBy(() -> service.consume(" "))
                .isInstanceOf(InvalidTokenException.class);
    }
}
