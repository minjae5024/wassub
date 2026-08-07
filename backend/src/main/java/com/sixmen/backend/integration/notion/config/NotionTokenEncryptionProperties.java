package com.sixmen.backend.integration.notion.config;

import java.util.Base64;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Notion token을 데이터베이스에 저장하기 전에 암호화할 키 설정을 보관한다. */
@ConfigurationProperties(prefix = "integration.notion.token-encryption")
public record NotionTokenEncryptionProperties(String keyBase64) {

    private static final int AES_256_KEY_BYTES = 32;

    /** 잘못된 키로 애플리케이션이 시작되어 복구 불가능한 암호문을 만들지 않도록 즉시 검증한다. */
    public NotionTokenEncryptionProperties {
        if (!hasExpectedKeyLength(keyBase64)) {
            throw new IllegalArgumentException("Notion token 암호화 키 설정이 올바르지 않습니다.");
        }
    }

    /** 로그와 디버거의 자동 문자열 변환 경로에서도 실제 키를 노출하지 않는다. */
    @Override
    public String toString() {
        return "NotionTokenEncryptionProperties[keyBase64=***]";
    }

    /** Base64 형식과 AES-256 키 길이를 함께 확인하며 실패 원인에 입력값을 포함하지 않는다. */
    private static boolean hasExpectedKeyLength(String encodedKey) {
        if (encodedKey == null || encodedKey.isBlank()) {
            return false;
        }
        try {
            return Base64.getDecoder().decode(encodedKey).length == AES_256_KEY_BYTES;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
