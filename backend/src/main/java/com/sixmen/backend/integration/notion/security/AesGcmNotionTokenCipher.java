package com.sixmen.backend.integration.notion.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Notion token을 목적별 AAD와 AES-256-GCM으로 인증 암호화한다. */
public final class AesGcmNotionTokenCipher implements NotionTokenCipher {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String VERSION = "v1";
    private static final String AAD_PREFIX = "notion-token:v1:";
    private static final String INVALID_KEY_MESSAGE = "Notion token 암호화 키 설정이 올바르지 않습니다.";
    private static final String INVALID_CIPHERTEXT_MESSAGE = "Notion 토큰 암호문이 올바르지 않습니다.";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom secureRandom;

    /** 운영 환경에서는 플랫폼 보안 난수로 매 암호화마다 새로운 IV를 생성한다. */
    public AesGcmNotionTokenCipher(String tokenKeyBase64, String cookieKeyBase64) {
        this(tokenKeyBase64, cookieKeyBase64, new SecureRandom());
    }

    /** 테스트가 IV 길이를 확인할 수 있게 난수 생성기만 주입하고 암호화 규칙은 동일하게 유지한다. */
    AesGcmNotionTokenCipher(String tokenKeyBase64, String cookieKeyBase64, SecureRandom secureRandom) {
        byte[] tokenKey = decodeKey(tokenKeyBase64);
        byte[] cookieKey = decodeKey(cookieKeyBase64);
        if (Arrays.equals(tokenKey, cookieKey)) {
            throw new IllegalArgumentException("Notion token 암호화 키는 OAuth 쿠키 암호화 키와 달라야 합니다.");
        }
        this.key = new SecretKeySpec(tokenKey, "AES");
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom은 필수입니다.");
    }

    /** 새 12바이트 IV와 목적별 AAD를 사용해 버전이 포함된 저장 문자열을 만든다. */
    @Override
    public String encrypt(String plaintext, NotionTokenPurpose purpose) {
        if (plaintext == null || plaintext.isBlank() || purpose == null) {
            throw new IllegalArgumentException(INVALID_CIPHERTEXT_MESSAGE);
        }
        byte[] iv = new byte[IV_BYTES];
        secureRandom.nextBytes(iv);
        try {
            Cipher cipher = initializedCipher(Cipher.ENCRYPT_MODE, iv, purpose);
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return VERSION + "." + encode(iv) + "." + encode(encrypted);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Notion token 암호화를 수행할 수 없습니다.");
        }
    }

    /** 버전·형식·인증 태그·목적을 모두 검증하고 어떤 실패든 민감값 없는 동일 메시지로 변환한다. */
    @Override
    public String decrypt(String ciphertext, NotionTokenPurpose purpose) {
        try {
            if (ciphertext == null || purpose == null) {
                throw new IllegalArgumentException();
            }
            String[] parts = ciphertext.split("\\.", -1);
            if (parts.length != 3 || !VERSION.equals(parts[0])) {
                throw new IllegalArgumentException();
            }
            byte[] iv = Base64.getUrlDecoder().decode(parts[1]);
            byte[] encrypted = Base64.getUrlDecoder().decode(parts[2]);
            if (iv.length != IV_BYTES || encrypted.length <= TAG_BITS / Byte.SIZE) {
                throw new IllegalArgumentException();
            }
            Cipher cipher = initializedCipher(Cipher.DECRYPT_MODE, iv, purpose);
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalArgumentException(INVALID_CIPHERTEXT_MESSAGE);
        }
    }

    /** 암복호화 양쪽에 동일한 목적별 AAD를 적용해 컬럼 간 암호문 교체를 인증 실패로 만든다. */
    private Cipher initializedCipher(int mode, byte[] iv, NotionTokenPurpose purpose)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD((AAD_PREFIX + purpose.aadValue()).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    /** 키 값 자체를 오류에 포함하지 않으면서 Base64 형식과 AES-256 길이를 검증한다. */
    private static byte[] decodeKey(String encodedKey) {
        try {
            byte[] decoded = Base64.getDecoder().decode(encodedKey);
            if (decoded.length != KEY_BYTES) {
                throw new IllegalArgumentException(INVALID_KEY_MESSAGE);
            }
            return decoded;
        } catch (NullPointerException | IllegalArgumentException exception) {
            throw new IllegalArgumentException(INVALID_KEY_MESSAGE);
        }
    }

    /** padding 없는 URL-safe Base64로 바이너리 필드를 저장 가능한 문자열로 변환한다. */
    private static String encode(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }
}
