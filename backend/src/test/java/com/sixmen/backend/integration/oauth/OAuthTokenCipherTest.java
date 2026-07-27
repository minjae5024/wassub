package com.sixmen.backend.integration.oauth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OAuthTokenCipherTest {
    private OAuthTokenCipher cipher;

    @BeforeEach
    void setUp() {
        cipher = new OAuthTokenCipher(new OAuthTokenProperties("VGhpc0lzQVRlc3RLZXlGb3JPRzI1NkJpdHMhISEhISE="));
    }

    @Test
    void encrypt_decrypt_round_trip() {
        String encrypted = cipher.encrypt("access-token");
        assertEquals("access-token", cipher.decrypt(encrypted));
    }

    @Test
    void encryption_uses_random_iv() {
        assertNotEquals(cipher.encrypt("same"), cipher.encrypt("same"));
    }

    @Test
    void tampered_ciphertext_is_rejected() {
        String encrypted = cipher.encrypt("secret");
        String tampered = encrypted.substring(0, encrypted.length() - 1)
                + (encrypted.endsWith("A") ? "B" : "A");
        assertThrows(OAuthTokenException.class, () -> cipher.decrypt(tampered));
    }

    @Test
    void malformed_ciphertext_is_rejected() {
        assertThrows(OAuthTokenException.class, () -> cipher.decrypt("not-a-valid-ciphertext"));
    }
}
