package com.sixmen.backend.integration.notion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** access token 평문과 암호문을 호출 사이에서 안전하게 전달하는 snapshot 규칙을 검증한다. */
class NotionAccessTokenSnapshotTest {

    /** 두 token 표현이 모두 있으면 접근자는 값을 제공하되 문자열 표현에서는 모두 마스킹해야 한다. */
    @Test
    void masksPlaintextAndCiphertextInToString() {
        NotionAccessTokenSnapshot snapshot = new NotionAccessTokenSnapshot(
                "plain-access-token", "encrypted-access-token");

        assertThat(snapshot.accessToken()).isEqualTo("plain-access-token");
        assertThat(snapshot.accessTokenCiphertext()).isEqualTo("encrypted-access-token");
        assertThat(snapshot.toString())
                .doesNotContain("plain-access-token")
                .doesNotContain("encrypted-access-token");
    }

    /** token 평문이나 암호문이 없으면 401 비교와 API 호출을 안전하게 수행할 수 없으므로 거부해야 한다. */
    @Test
    void rejectsMissingTokenValues() {
        assertThatThrownBy(() -> new NotionAccessTokenSnapshot(null, "ciphertext"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionAccessTokenSnapshot(" ", "ciphertext"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionAccessTokenSnapshot("access-token", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionAccessTokenSnapshot("access-token", " "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
