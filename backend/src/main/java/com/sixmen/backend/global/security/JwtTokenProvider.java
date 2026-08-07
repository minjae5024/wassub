package com.sixmen.backend.global.security;

import com.sixmen.backend.user.domain.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.Map;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * JWT 발급·검증.
 *
 * <p>AT 클레임: iss, sub(userId), email, role, type=access.
 * RT 클레임: sub(userId), type=refresh.
 * 클레임 조회(type, sub 등)는 호출부에서 getPayload().get(...)으로 인라인 — 별도 getter 안 만듦.
 */
@Component
public class JwtTokenProvider {

    private static final String ISSUER = "sixmen-backend";

    private final SecretKey key;
    private final Duration accessExpiration;
    private final Duration refreshExpiration;

    public JwtTokenProvider(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.access-token-expiration}") long accessExpirationSeconds,
            @Value("${app.jwt.refresh-token-expiration}") long refreshExpirationSeconds
    ) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessExpiration = Duration.ofSeconds(accessExpirationSeconds);
        this.refreshExpiration = Duration.ofSeconds(refreshExpirationSeconds);
    }

    public String generateAccessToken(User user) {
        Date now = new Date();
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.getId()))
                .claims(Map.of(
                        "email", user.getEmail(),
                        "role", user.getRole(),
                        "type", "access"
                ))
                .issuedAt(now)
                .expiration(new Date(now.getTime() + accessExpiration.toMillis()))
                .signWith(key)
                .compact();
    }

    public String generateRefreshToken(Long userId) {
        Date now = new Date();
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(userId))
                .claims(Map.of("type", "refresh"))
                .issuedAt(now)
                .expiration(new Date(now.getTime() + refreshExpiration.toMillis()))
                .signWith(key)
                .compact();
    }

    public Jws<Claims> parse(String token) throws JwtException {
        return Jwts.parser()
                .verifyWith(key)
                .requireIssuer(ISSUER)
                .build()
                .parseSignedClaims(token);
    }

    /**
     * RT 검증 전용 헬퍼. 서명/만료/type=refresh를 한 번에 검증하고 userId를 반환.
     * 실패 시 JwtException. AuthService가 Jws 타입을 직접 다루지 않게 함 (테스트 단순화).
     */
    public Long parseRefreshToken(String token) throws JwtException {
        Jws<Claims> parsed = parse(token);
        if (!"refresh".equals(parsed.getPayload().get("type"))) {
            throw new MalformedJwtException("not a refresh token");
        }
        return Long.valueOf(parsed.getPayload().getSubject());
    }
}
