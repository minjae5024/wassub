package com.sixmen.backend.integration.notion.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** SecureRandom 기반 state의 바이트 길이와 인코딩 형식을 검증한다. */
class SecureRandomOAuthStateGeneratorTest {

    /** state는 정확히 32바이트의 난수를 URL-safe Base64 padding 없이 표현해야 한다. */
    @Test
    void generatesThirtyTwoRandomBytesAsUrlSafeBase64WithoutPadding() {
        RecordingSecureRandom secureRandom = new RecordingSecureRandom();
        OAuthStateGenerator generator = new SecureRandomOAuthStateGenerator(secureRandom);

        String state = generator.generate();

        assertThat(secureRandom.requestedBytes()).isEqualTo(32);
        assertThat(state).doesNotContain("=").matches("[A-Za-z0-9_-]+");
        assertThat(Base64.getUrlDecoder().decode(state)).hasSize(32);
    }

    /** 서로 다른 호출은 state 재사용을 막기 위해 서로 다른 난수 결과를 생성해야 한다. */
    @Test
    void generatesDifferentStateForEachCall() {
        OAuthStateGenerator generator = new SecureRandomOAuthStateGenerator();

        assertThat(generator.generate()).isNotEqualTo(generator.generate());
    }

    /** 테스트에서 요청받은 난수 바이트 수를 관찰하면서 결정적인 값을 채운다. */
    private static final class RecordingSecureRandom extends SecureRandom {

        private int requestedBytes;

        @Override
        public void nextBytes(byte[] bytes) {
            requestedBytes = bytes.length;
            for (int index = 0; index < bytes.length; index++) {
                bytes[index] = (byte) index;
            }
        }

        int requestedBytes() {
            return requestedBytes;
        }
    }
}
