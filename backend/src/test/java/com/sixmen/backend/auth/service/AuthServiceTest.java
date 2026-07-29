package com.sixmen.backend.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.auth.dto.TokenResponse;
import com.sixmen.backend.global.exception.InvalidTokenException;
import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private JwtTokenProvider jwtTokenProvider;
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> valueOps;
    @InjectMocks private AuthService authService;

    private User savedUser;

    @BeforeEach
    void setUp() {
        savedUser = User.create("Test User", "user@example.com");
        // User.create()는 id가 null. ConcurrentHashMap이 null 키를 거부하므로 id 주입.
        ReflectionTestUtils.setField(savedUser, "id", 1L);
        // @Value 필드는 @InjectMocks가 주입 못 함 — 수동 주입
        ReflectionTestUtils.setField(authService, "accessTokenExpirationSeconds", 3600L);
        ReflectionTestUtils.setField(authService, "refreshTokenExpirationSeconds", 1209600L);
    }

    @Test
    @DisplayName("issueTokens는 SSAFY AT/RT만 발급하고 저장한다")
    void issueTokens_storesOnlySsafyRefreshToken() {
        when(jwtTokenProvider.generateAccessToken(savedUser)).thenReturn("ssafy-at");
        when(jwtTokenProvider.generateRefreshToken(1L)).thenReturn("ssafy-rt");
        when(redis.opsForValue()).thenReturn(valueOps);

        TokenResponse response = authService.issueTokens(savedUser);

        assertThat(response.accessToken()).isEqualTo("ssafy-at");
        assertThat(response.refreshToken()).isEqualTo("ssafy-rt");
        assertThat(response.expiresIn()).isEqualTo(3600L);
        verify(valueOps).set(AuthService.REFRESH_KEY_PREFIX + 1L, "ssafy-rt", Duration.ofSeconds(1209600L));
    }

    @Test
    @DisplayName("유효한 Refresh Token으로 재발급하면 새로운 AT/RT를 반환하고 RT를 rotate한다")
    void refresh_validToken_returnsNewTokens() {
        storeRefreshToken(1L, "old-rt");
        when(jwtTokenProvider.parseRefreshToken("old-rt")).thenReturn(1L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(savedUser));
        when(jwtTokenProvider.generateAccessToken(savedUser)).thenReturn("new-at");
        when(jwtTokenProvider.generateRefreshToken(1L)).thenReturn("new-rt");

        TokenResponse response = authService.refresh("old-rt");

        assertThat(response.accessToken()).isEqualTo("new-at");
        assertThat(response.refreshToken()).isEqualTo("new-rt");
        verify(valueOps).set(AuthService.REFRESH_KEY_PREFIX + 1L, "new-rt", Duration.ofSeconds(1209600L));
    }

    @Test
    @DisplayName("저장된 RT와 불일치하는 RT로 재발급하면 InvalidTokenException(401)을 던진다")
    void refresh_tokenMismatch_throwsInvalidToken() {
        storeRefreshToken(1L, "stored-rt");
        when(jwtTokenProvider.parseRefreshToken("other-rt")).thenReturn(1L);

        assertThatThrownBy(() -> authService.refresh("other-rt"))
                .isInstanceOf(InvalidTokenException.class);
        verify(redis).delete(AuthService.REFRESH_KEY_PREFIX + 1L);
    }

    @Test
    @DisplayName("저장된 RT가 없으면 InvalidTokenException(401)을 던진다")
    void refresh_missingStoredToken_throwsInvalidToken() {
        when(jwtTokenProvider.parseRefreshToken("missing-rt")).thenReturn(1L);
        when(valueOps.get(AuthService.REFRESH_KEY_PREFIX + 1L)).thenReturn(null);
        when(redis.opsForValue()).thenReturn(valueOps);

        assertThatThrownBy(() -> authService.refresh("missing-rt"))
                .isInstanceOf(InvalidTokenException.class);
        verify(redis, never()).delete(anyString());
    }

    @Test
    @DisplayName("로그아웃하면 저장된 Refresh Token을 삭제한다")
    void logout_clearsRefreshToken() {
        authService.logout(1L);
        verify(redis).delete(AuthService.REFRESH_KEY_PREFIX + 1L);
        verify(jwtTokenProvider, never()).generateRefreshToken(anyLong());
    }

    private void storeRefreshToken(Long userId, String token) {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(AuthService.REFRESH_KEY_PREFIX + userId)).thenReturn(token);
    }
}
