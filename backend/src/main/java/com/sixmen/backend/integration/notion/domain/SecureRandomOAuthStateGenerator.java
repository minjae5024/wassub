package com.sixmen.backend.integration.notion.domain;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;

/** SecureRandom의 32바이트 난수를 URL-safe Base64 state로 변환한다. */
public final class SecureRandomOAuthStateGenerator implements OAuthStateGenerator {

    private static final int STATE_BYTES = 32;

    private final SecureRandom secureRandom;

    /** 운영 환경의 기본 보안 난수 생성기를 사용한다. */
    public SecureRandomOAuthStateGenerator() {
        this(new SecureRandom());
    }

    /** 테스트 또는 명시적인 보안 난수 공급자가 필요할 때 주입받는다. */
    public SecureRandomOAuthStateGenerator(SecureRandom secureRandom) {
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom");
    }

    /** 32바이트 난수를 생성하고 URL에서 안전한 padding 없는 문자열로 반환한다. */
    @Override
    public String generate() {
        byte[] randomBytes = new byte[STATE_BYTES];
        secureRandom.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }
}
