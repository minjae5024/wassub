package com.sixmen.backend.integration.notion.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.domain.NotionOAuthAttempt;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** Notion OAuth 시도 쿠키 값의 인증 암호화 형식과 변조 거부 규칙을 검증한다. */
class AesGcmNotionOAuthAttemptCookieCodecTest {

    private static final String KEY_BASE64 = Base64.getEncoder().encodeToString(new byte[32]);
    private static final NotionOAuthAttempt ATTEMPT = new NotionOAuthAttempt(
            "sensitive-state",
            42L,
            10L,
            "/notion/complete",
            Instant.parse("2026-07-22T00:00:00Z"),
            Instant.parse("2026-07-22T00:05:00Z")
    );

    /** 암호화한 쿠키 값은 동일한 Codec으로 원래 불변 도메인 객체까지 복원되어야 한다. */
    @Test
    void encryptsAndDecryptsAttempt() {
        NotionOAuthAttemptCookieCodec codec = new AesGcmNotionOAuthAttemptCookieCodec(KEY_BASE64);

        String encoded = codec.encode(ATTEMPT);

        assertThat(codec.decode(encoded)).isEqualTo(ATTEMPT);
    }

    /** 결과는 v1, 12바이트 IV, ciphertext와 인증 태그의 세 부분으로 구성해야 한다. */
    @Test
    void usesVersionedUrlSafeFormatWithTwelveByteIvAndNoPadding() {
        RecordingSecureRandom secureRandom = new RecordingSecureRandom();
        NotionOAuthAttemptCookieCodec codec = new AesGcmNotionOAuthAttemptCookieCodec(KEY_BASE64, secureRandom);

        String encoded = codec.encode(ATTEMPT);
        String[] parts = encoded.split("\\.", -1);

        assertThat(parts).hasSize(3);
        assertThat(parts[0]).isEqualTo("v2");
        assertThat(Base64.getUrlDecoder().decode(parts[1])).hasSize(12);
        assertThat(Base64.getUrlDecoder().decode(parts[2])).isNotEmpty();
        assertThat(encoded).doesNotContain("=");
        assertThat(secureRandom.requestedBytes()).isEqualTo(12);
    }

    /** 새 IV를 사용하므로 같은 객체를 반복해서 암호화해도 쿠키 원문은 달라야 한다. */
    @Test
    void producesDifferentCookieValueForSameAttempt() {
        NotionOAuthAttemptCookieCodec codec = new AesGcmNotionOAuthAttemptCookieCodec(KEY_BASE64);

        assertThat(codec.encode(ATTEMPT)).isNotEqualTo(codec.encode(ATTEMPT));
    }

    /** ciphertext 또는 인증 태그가 변조되면 복호화 결과를 반환하지 않아야 한다. */
    @Test
    void rejectsTamperedCiphertextWithoutExposingSensitiveValues() {
        NotionOAuthAttemptCookieCodec codec = new AesGcmNotionOAuthAttemptCookieCodec(KEY_BASE64);
        String encoded = codec.encode(ATTEMPT);
        String tampered = tamperCiphertext(encoded);

        assertThatThrownBy(() -> codec.decode(tampered))
                .isInstanceOf(InvalidNotionOAuthAttemptCookieException.class)
                .hasMessageNotContaining(encoded)
                .hasMessageNotContaining(tampered)
                .hasMessageNotContaining(ATTEMPT.state());
    }

    /** 실제 ciphertext 바이트를 변경해 GCM 인증 실패를 결정적으로 발생시킨다. */
    private String tamperCiphertext(String encodedCookie) {
        String[] parts = encodedCookie.split("\\.", -1);
        byte[] ciphertext = Base64.getUrlDecoder().decode(parts[2]);
        ciphertext[0] ^= 1;
        return parts[0] + "." + parts[1] + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(ciphertext);
    }

    /** Base64 해독 결과가 정확히 32바이트가 아니면 AES-256 키로 사용할 수 없다. */
    @Test
    void rejectsEncryptionKeyThatIsNotThirtyTwoBytes() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> new AesGcmNotionOAuthAttemptCookieCodec(shortKey))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(shortKey);
    }

    /** 테스트에서 Codec이 요청한 IV 바이트 수를 기록하면서 매번 다른 값을 채운다. */
    private static final class RecordingSecureRandom extends SecureRandom {

        private int requestedBytes;
        private byte seed;

        @Override
        public void nextBytes(byte[] bytes) {
            requestedBytes = bytes.length;
            seed++;
            for (int index = 0; index < bytes.length; index++) {
                bytes[index] = (byte) (seed + index);
            }
        }

        int requestedBytes() {
            return requestedBytes;
        }
    }
}
