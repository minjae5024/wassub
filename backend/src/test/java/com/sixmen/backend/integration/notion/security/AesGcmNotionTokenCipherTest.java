package com.sixmen.backend.integration.notion.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** Notion access·refresh token의 AES-GCM 암호화 경계와 위변조 방지 규칙을 검증한다. */
class AesGcmNotionTokenCipherTest {

    private static final String TOKEN_KEY_BASE64 = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String COOKIE_KEY_BASE64 = Base64.getEncoder().encodeToString(new byte[] {
            1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    });

    /**
     * 검증 상황: access token을 저장 가능한 문자열로 암호화한 뒤 같은 목적의 Cipher로 복원한다.
     *
     * 기대 결과: 데이터베이스에는 원문 대신 암호문만 저장하면서 callback 이후 필요한 토큰을 정확히 되살릴 수 있다.
     */
    @Test
    void encryptsAndDecryptsTokenForSamePurpose() {
        NotionTokenCipher cipher = new AesGcmNotionTokenCipher(TOKEN_KEY_BASE64, COOKIE_KEY_BASE64);

        String encrypted = cipher.encrypt("access-token-value", NotionTokenPurpose.ACCESS_TOKEN);

        assertThat(cipher.decrypt(encrypted, NotionTokenPurpose.ACCESS_TOKEN)).isEqualTo("access-token-value");
    }

    /**
     * 검증 상황: 같은 원문 access token을 연속으로 암호화한다.
     *
     * 기대 결과: 매번 새 IV를 사용한 v1 형식의 서로 다른 값이 생성되어 동일 토큰의 반복 저장 여부를 추론하기 어렵다.
     */
    @Test
    void producesDifferentVersionedCiphertextsForSameToken() {
        NotionTokenCipher cipher = new AesGcmNotionTokenCipher(TOKEN_KEY_BASE64, COOKIE_KEY_BASE64);

        String first = cipher.encrypt("access-token-value", NotionTokenPurpose.ACCESS_TOKEN);
        String second = cipher.encrypt("access-token-value", NotionTokenPurpose.ACCESS_TOKEN);

        assertThat(first).startsWith("v1.").doesNotContain("=").isNotEqualTo(second);
    }

    /**
     * 검증 상황: 암호화할 때 주입한 난수 생성기가 요청받은 IV 바이트 수를 기록한다.
     *
     * 검증 이유: GCM 권장 형식인 12바이트 IV를 매 암호화마다 생성해야 같은 token의 반복 저장을 구분할 수 있다.
     *
     * 기대 결과: URL-safe 형식이 유지되고 난수 생성기는 정확히 12바이트를 요청받는다.
     */
    @Test
    void usesTwelveByteIvForEachEncryption() {
        RecordingSecureRandom secureRandom = new RecordingSecureRandom();
        NotionTokenCipher cipher = new AesGcmNotionTokenCipher(
                TOKEN_KEY_BASE64,
                COOKIE_KEY_BASE64,
                secureRandom
        );

        String encrypted = cipher.encrypt("access-token-value", NotionTokenPurpose.ACCESS_TOKEN);

        assertThat(encrypted).startsWith("v1.").doesNotContain("=");
        assertThat(secureRandom.requestedBytes()).isEqualTo(12);
    }

    /**
     * 검증 상황: access token 목적의 암호문을 refresh token으로 바꿔 복호화를 시도한다.
     *
     * 기대 결과: 목적별 AAD가 다르므로 token 컬럼을 서로 바꿔치기한 데이터는 인증 태그 검증에서 거부된다.
     */
    @Test
    void rejectsCiphertextWhenPurposeDoesNotMatch() {
        NotionTokenCipher cipher = new AesGcmNotionTokenCipher(TOKEN_KEY_BASE64, COOKIE_KEY_BASE64);
        String encrypted = cipher.encrypt("access-token-value", NotionTokenPurpose.ACCESS_TOKEN);

        assertThatThrownBy(() -> cipher.decrypt(encrypted, NotionTokenPurpose.REFRESH_TOKEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Notion 토큰 암호문이 올바르지 않습니다.")
                .hasMessageNotContaining(encrypted);
    }

    /**
     * 검증 상황: 저장된 암호문의 마지막 문자를 변경하거나 버전·구분자 형식을 훼손한다.
     *
     * 기대 결과: 원문이나 암호문을 포함하지 않는 고정 오류 메시지로만 거부해 로그와 응답에서 민감정보가 새지 않는다.
     */
    @Test
    void rejectsTamperedAndMalformedCiphertextWithFixedSafeMessage() {
        NotionTokenCipher cipher = new AesGcmNotionTokenCipher(TOKEN_KEY_BASE64, COOKIE_KEY_BASE64);
        String encrypted = cipher.encrypt("access-token-value", NotionTokenPurpose.ACCESS_TOKEN);
        String[] parts = encrypted.split("\\.");
        char replacement = parts[2].charAt(0) == 'A' ? 'B' : 'A';
        String tampered = parts[0] + "." + parts[1] + "." + replacement + parts[2].substring(1);

        assertThatThrownBy(() -> cipher.decrypt(tampered, NotionTokenPurpose.ACCESS_TOKEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Notion 토큰 암호문이 올바르지 않습니다.")
                .hasMessageNotContaining(encrypted)
                .hasMessageNotContaining(tampered);
        assertThatThrownBy(() -> cipher.decrypt("v2.invalid.value", NotionTokenPurpose.ACCESS_TOKEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Notion 토큰 암호문이 올바르지 않습니다.");
    }

    /**
     * 검증 상황: cookie attempt 암호화와 동일한 Base64 키를 token 암호화에 재사용하려 한다.
     *
     * 기대 결과: 용도가 다른 키의 재사용을 시작 단계에서 막아 쿠키 키가 유출됐을 때의 영향 범위를 토큰 저장소까지 넓히지 않는다.
     */
    @Test
    void rejectsTokenKeyThatMatchesCookieEncryptionKey() {
        assertThatThrownBy(() -> new AesGcmNotionTokenCipher(TOKEN_KEY_BASE64, TOKEN_KEY_BASE64))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Notion token 암호화 키는 OAuth 쿠키 암호화 키와 달라야 합니다.")
                .hasMessageNotContaining(TOKEN_KEY_BASE64);
    }

    /**
     * 검증 상황: Cipher가 생성에 사용할 Base64 키가 AES-256 길이를 만족하지 않는다.
     *
     * 기대 결과: 키 자체는 오류 메시지에 포함하지 않고 잘못된 암호화 구성을 즉시 거부한다.
     */
    @Test
    void rejectsKeyThatDoesNotDecodeToThirtyTwoBytes() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> new AesGcmNotionTokenCipher(shortKey, COOKIE_KEY_BASE64))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Notion token 암호화 키 설정이 올바르지 않습니다.")
                .hasMessageNotContaining(shortKey);
    }

    /** 테스트에서 예측 가능한 IV 길이 요구만 확인할 수 있도록 요청된 바이트 수를 기록한다. */
    private static final class RecordingSecureRandom extends SecureRandom {

        private int requestedBytes;

        @Override
        public void nextBytes(byte[] bytes) {
            requestedBytes = bytes.length;
            for (int index = 0; index < bytes.length; index++) {
                bytes[index] = (byte) (index + 1);
            }
        }

        /** IV 생성 시 실제로 요구된 바이트 수를 반환한다. */
        int requestedBytes() {
            return requestedBytes;
        }
    }
}
