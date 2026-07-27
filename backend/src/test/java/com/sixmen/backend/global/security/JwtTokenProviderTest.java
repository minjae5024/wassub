package com.sixmen.backend.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.user.domain.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class JwtTokenProviderTest {

    private JwtTokenProvider provider;

    @BeforeEach
    void setUp() {
        provider = new JwtTokenProvider(
                "test-secret-must-be-at-least-32-bytes-long-for-hs256",
                3600L,
                1209600L
        );
    }

    @Test
    @DisplayName("Access Token을 발급하면 이메일·권한·type=access 클레임과 발급자가 설정된다")
    void generateAccessToken() {
        // User.of()는 id가 null이므로 sub="null". email/role/type 검증에 집중.
        User user = User.of("Test User", "user@example.com", "hashed", "USER");

        String token = provider.generateAccessToken(user);
        Jws<Claims> parsed = provider.parse(token);

        assertThat(parsed.getPayload().get("email")).isEqualTo("user@example.com");
        assertThat(parsed.getPayload().get("role")).isEqualTo("USER");
        assertThat(parsed.getPayload().get("type")).isEqualTo("access");
        assertThat(parsed.getPayload().getIssuer()).isEqualTo("sixmen-backend");
    }

    @Test
    @DisplayName("Refresh Token을 발급하면 type=refresh 클레임과 sub=userId가 설정된다")
    void generateRefreshToken() {
        String token = provider.generateRefreshToken(42L);

        Jws<Claims> parsed = provider.parse(token);

        assertThat(parsed.getPayload().get("type")).isEqualTo("refresh");
        assertThat(parsed.getPayload().getSubject()).isEqualTo("42");
    }

    @Test
    @DisplayName("서명 검증에 실패하는 토큰을 파싱하면 JwtException을 던진다")
    void parse_invalidToken_throwsJwtException() {
        assertThatThrownBy(() -> provider.parse("not-a-jwt"))
                .isInstanceOf(JwtException.class);
    }
}
