package com.sixmen.backend.auth.service;

import com.sixmen.backend.auth.dto.TokenResponse;
import com.sixmen.backend.global.exception.InvalidTokenException;
import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import io.jsonwebtoken.JwtException;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    public static final String REFRESH_KEY_PREFIX = "auth:refresh:";

    private final UserRepository userRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final StringRedisTemplate redis;

    @Value("${app.jwt.access-token-expiration}")
    private long accessTokenExpirationSeconds;

    @Value("${app.jwt.refresh-token-expiration}")
    private long refreshTokenExpirationSeconds;

    @Transactional
    public TokenResponse refresh(String refreshToken) {
        Long userId;
        try {
            userId = jwtTokenProvider.parseRefreshToken(refreshToken);
        } catch (JwtException e) {
            throw new InvalidTokenException();
        }

        String key = REFRESH_KEY_PREFIX + userId;
        String stored = redis.opsForValue().get(key);
        if (stored == null) {
            throw new InvalidTokenException();
        }
        if (!stored.equals(refreshToken)) {
            redis.delete(key);
            throw new InvalidTokenException();
        }

        User user = userRepository.findById(userId)
                .orElseThrow(InvalidTokenException::new);
        return issueTokens(user);
    }

    public void logout(Long userId) {
        redis.delete(REFRESH_KEY_PREFIX + userId);
    }

    public TokenResponse issueTokens(User user) {
        String accessToken = jwtTokenProvider.generateAccessToken(user);
        String refreshToken = jwtTokenProvider.generateRefreshToken(user.getId());
        redis.opsForValue().set(
                REFRESH_KEY_PREFIX + user.getId(),
                refreshToken,
                Duration.ofSeconds(refreshTokenExpirationSeconds)
        );
        return new TokenResponse(accessToken, refreshToken, accessTokenExpirationSeconds);
    }
}
