package com.sixmen.backend.integration.notion.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 주입된 시간·state 생성기·허용 경로로 OAuth 시도를 만드는 규칙을 검증한다. */
class NotionOAuthAttemptFactoryTest {

    private static final Instant NOW = Instant.parse("2026-07-22T00:00:00Z");
    private static final Duration ATTEMPT_TTL = Duration.ofMinutes(5);

    /** Factory는 주입된 값만 사용해 생성 시각과 만료 시각이 결정적인 시도를 만들어야 한다. */
    @Test
    void createsAttemptFromInjectedClockAndStateGenerator() {
        NotionOAuthAttemptFactory factory = new NotionOAuthAttemptFactory(
                Clock.fixed(NOW, ZoneOffset.UTC),
                () -> "generated-state",
                ATTEMPT_TTL,
                Set.of("/notion/complete")
        );

        NotionOAuthAttempt attempt = factory.create(42L, 10L, "/notion/complete");

        assertThat(attempt.state()).isEqualTo("generated-state");
        assertThat(attempt.userId()).isEqualTo(42L);
        assertThat(attempt.workspaceId()).isEqualTo(10L);
        assertThat(attempt.returnPath()).isEqualTo("/notion/complete");
        assertThat(attempt.createdAt()).isEqualTo(NOW);
        assertThat(attempt.expiresAt()).isEqualTo(NOW.plus(ATTEMPT_TTL));
    }

    /** 허용 경로와 한 글자라도 다른 returnPath는 외부 redirect 후보가 될 수 있으므로 거부한다. */
    @Test
    void rejectsReturnPathThatDoesNotExactlyMatchAllowedPath() {
        NotionOAuthAttemptFactory factory = factoryWith(Set.of("/notion/complete"));

        assertThatThrownBy(() -> factory.create(42L, 10L, "/notion/complete/"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** 생성 후 원본 허용 목록이 바뀌어도 Factory의 보안 경계는 변경되지 않아야 한다. */
    @Test
    void defensivelyCopiesAllowedReturnPaths() {
        Set<String> mutablePaths = new HashSet<>();
        mutablePaths.add("/notion/complete");
        NotionOAuthAttemptFactory factory = factoryWith(mutablePaths);

        mutablePaths.clear();
        mutablePaths.add("/unexpected");

        assertThat(factory.create(42L, 10L, "/notion/complete").returnPath())
                .isEqualTo("/notion/complete");
        assertThatThrownBy(() -> factory.create(42L, 10L, "/unexpected"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** 공통 테스트 값으로 Factory를 구성한다. */
    private NotionOAuthAttemptFactory factoryWith(Set<String> allowedReturnPaths) {
        return new NotionOAuthAttemptFactory(
                Clock.fixed(NOW, ZoneOffset.UTC),
                () -> "generated-state",
                ATTEMPT_TTL,
                allowedReturnPaths
        );
    }
}
