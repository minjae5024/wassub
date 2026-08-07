package com.sixmen.backend.integration.notion.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * OAuth 시작 시점의 사용자 문맥과 만료 규칙을 순수 도메인 수준에서 검증한다.
 */
class NotionOAuthAttemptTest {

    private static final Instant CREATED_AT = Instant.parse("2026-07-22T00:00:00Z");
    private static final Instant EXPIRES_AT = Instant.parse("2026-07-22T00:05:00Z");

    /** 유효한 입력은 변경 불가능한 OAuth 시도 값으로 보존되어야 한다. */
    @Test
    void createsImmutableAttemptWithValidValues() {
        NotionOAuthAttempt attempt = new NotionOAuthAttempt(
                "sensitive-state", 42L, 10L, "/notion/complete", CREATED_AT, EXPIRES_AT
        );

        assertThat(attempt.state()).isEqualTo("sensitive-state");
        assertThat(attempt.userId()).isEqualTo(42L);
        assertThat(attempt.workspaceId()).isEqualTo(10L);
        assertThat(attempt.returnPath()).isEqualTo("/notion/complete");
        assertThat(attempt.createdAt()).isEqualTo(CREATED_AT);
        assertThat(attempt.expiresAt()).isEqualTo(EXPIRES_AT);
    }

    /** userId가 0 이하이면 OAuth 시작 사용자를 표현할 수 없으므로 거부한다. */
    @Test
    void rejectsNonPositiveServiceUserId() {
        assertThatThrownBy(() -> new NotionOAuthAttempt(
                "state", 0L, 10L, "/notion/complete", CREATED_AT, EXPIRES_AT
        )).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNonPositiveWorkspaceId() {
        assertThatThrownBy(() -> new NotionOAuthAttempt(
                "state", 42L, 0L, "/notion/complete", CREATED_AT, EXPIRES_AT
        )).isInstanceOf(IllegalArgumentException.class);
    }

    /** expiresAt이 createdAt과 같거나 앞서면 유효한 시도 수명이 없으므로 거부한다. */
    @Test
    void rejectsExpiresAtNotAfterCreatedAt() {
        assertThatThrownBy(() -> new NotionOAuthAttempt(
                "state", 42L, 10L, "/notion/complete", CREATED_AT, CREATED_AT
        )).isInstanceOf(IllegalArgumentException.class);
    }

    /** 현재 시각이 만료 시각과 같은 경계부터 만료된 것으로 판단한다. */
    @Test
    void expiresAtBoundaryAndAfter() {
        NotionOAuthAttempt attempt = new NotionOAuthAttempt(
                "state", 42L, 10L, "/notion/complete", CREATED_AT, EXPIRES_AT
        );

        assertThat(attempt.isExpired(EXPIRES_AT.minusNanos(1))).isFalse();
        assertThat(attempt.isExpired(EXPIRES_AT)).isTrue();
        assertThat(attempt.isExpired(EXPIRES_AT.plusSeconds(1))).isTrue();
    }

    /** 디버깅 문자열은 공격에 재사용될 수 있는 state 원문을 노출하지 않아야 한다. */
    @Test
    void masksStateInToString() {
        NotionOAuthAttempt attempt = new NotionOAuthAttempt(
                "sensitive-state", 42L, 10L, "/notion/complete", CREATED_AT, EXPIRES_AT
        );

        assertThat(attempt.toString())
                .doesNotContain("sensitive-state")
                .contains("***");
    }
}
