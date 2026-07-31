package com.sixmen.backend.integration.notion.security;

import com.sixmen.backend.integration.notion.domain.NotionOAuthAttempt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** AES-256-GCM으로 Notion OAuth 시도를 인증 암호화하는 순수 Java Codec이다. */
public final class AesGcmNotionOAuthAttemptCookieCodec implements NotionOAuthAttemptCookieCodec {

    private static final String VERSION = "v2";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final byte[] AAD = "notion-oauth-attempt:v2".getBytes(StandardCharsets.UTF_8);
    private static final int AES_256_KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int GCM_TAG_BYTES = GCM_TAG_BITS / Byte.SIZE;

    private final SecretKey secretKey;
    private final SecureRandom secureRandom;

    /** Base64 키와 운영 환경의 기본 보안 난수 생성기로 Codec을 구성한다. */
    public AesGcmNotionOAuthAttemptCookieCodec(String encryptionKeyBase64) {
        this(encryptionKeyBase64, new SecureRandom());
    }

    /** Base64 키를 검증하고 테스트 가능한 난수 공급자를 주입받는다. */
    public AesGcmNotionOAuthAttemptCookieCodec(String encryptionKeyBase64, SecureRandom secureRandom) {
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom");
        byte[] decodedKey;
        try {
            decodedKey = Base64.getDecoder().decode(encryptionKeyBase64);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("쿠키 암호화 키는 유효한 Base64여야 합니다.");
        }
        if (decodedKey.length != AES_256_KEY_BYTES) {
            Arrays.fill(decodedKey, (byte) 0);
            throw new IllegalArgumentException("쿠키 암호화 키는 Base64 해독 후 32바이트여야 합니다.");
        }
        this.secretKey = new SecretKeySpec(decodedKey, "AES");
        Arrays.fill(decodedKey, (byte) 0);
    }

    /** 매번 새 12바이트 IV를 사용해 v1.{iv}.{ciphertextAndTag} 형식으로 암호화한다. */
    @Override
    public String encode(NotionOAuthAttempt attempt) {
        Objects.requireNonNull(attempt, "attempt");
        try {
            byte[] iv = new byte[IV_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(AAD);
            byte[] ciphertextAndTag = cipher.doFinal(serialize(attempt));
            Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
            return VERSION + "." + encoder.encodeToString(iv) + "." + encoder.encodeToString(ciphertextAndTag);
        } catch (GeneralSecurityException | IOException exception) {
            throw new IllegalStateException("Notion OAuth 시도 쿠키를 암호화할 수 없습니다.", exception);
        }
    }

    /** 형식과 GCM 인증을 모두 통과한 데이터만 도메인 객체로 복원한다. */
    @Override
    public NotionOAuthAttempt decode(String encodedCookie) {
        try {
            String[] parts = Objects.requireNonNull(encodedCookie, "encodedCookie").split("\\.", -1);
            if (parts.length != 3 || !VERSION.equals(parts[0])) {
                throw new InvalidNotionOAuthAttemptCookieException();
            }
            Base64.Decoder decoder = Base64.getUrlDecoder();
            byte[] iv = decoder.decode(parts[1]);
            byte[] ciphertextAndTag = decoder.decode(parts[2]);
            if (iv.length != IV_BYTES || ciphertextAndTag.length <= GCM_TAG_BYTES) {
                throw new InvalidNotionOAuthAttemptCookieException();
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(AAD);
            return deserialize(cipher.doFinal(ciphertextAndTag));
        } catch (InvalidNotionOAuthAttemptCookieException exception) {
            throw exception;
        } catch (GeneralSecurityException | IOException | RuntimeException exception) {
            throw new InvalidNotionOAuthAttemptCookieException(exception);
        }
    }

    /** 필요한 도메인 필드만 순서가 고정된 바이너리 형식으로 기록한다. */
    private byte[] serialize(NotionOAuthAttempt attempt) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeUTF(attempt.state());
            output.writeLong(attempt.userId());
            output.writeLong(attempt.workspaceId());
            output.writeUTF(attempt.returnPath());
            writeInstant(output, attempt.createdAt());
            writeInstant(output, attempt.expiresAt());
        }
        return bytes.toByteArray();
    }

    /** 복호화된 필드를 읽고 남는 데이터가 없을 때만 도메인 객체를 생성한다. */
    private NotionOAuthAttempt deserialize(byte[] plaintext) throws IOException {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(plaintext))) {
            NotionOAuthAttempt attempt = new NotionOAuthAttempt(
                    input.readUTF(),
                    input.readLong(),
                    input.readLong(),
                    input.readUTF(),
                    readInstant(input),
                    readInstant(input)
            );
            if (input.available() != 0) {
                throw new IOException("복호화 데이터 형식이 올바르지 않습니다.");
            }
            return attempt;
        }
    }

    /** Instant의 초와 나노초를 손실 없이 기록한다. */
    private void writeInstant(DataOutputStream output, Instant instant) throws IOException {
        output.writeLong(instant.getEpochSecond());
        output.writeInt(instant.getNano());
    }

    /** 기록된 초와 나노초를 Instant로 복원한다. */
    private Instant readInstant(DataInputStream input) throws IOException {
        return Instant.ofEpochSecond(input.readLong(), input.readInt());
    }
}
