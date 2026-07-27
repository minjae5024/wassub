package com.sixmen.backend.integration.notion.client;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** token 응답의 승인 주체를 식별하는 최소 정보가 누락되지 않도록 검증한다. */
class NotionOwnerInfoTest {

    /** owner type과 사용자 ID는 연결 소유자를 식별하는 값이므로 null, 빈 문자열과 공백을 거부한다. */
    @Test
    void rejectsBlankRequiredValues() {
        assertThatThrownBy(() -> new NotionOwnerInfo(null, "owner-id"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionOwnerInfo(" ", "owner-id"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionOwnerInfo("user", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotionOwnerInfo("user", ""))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
