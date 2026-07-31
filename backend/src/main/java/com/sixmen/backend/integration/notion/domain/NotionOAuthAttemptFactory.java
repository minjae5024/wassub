package com.sixmen.backend.integration.notion.domain;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

/** 주입된 시간과 state 생성 규칙으로 유효한 Notion OAuth 시도를 생성한다. */
public final class NotionOAuthAttemptFactory {

    private final Clock clock;
    private final OAuthStateGenerator stateGenerator;
    private final Duration attemptTtl;
    private final Set<String> allowedReturnPaths;

    /**
     * 테스트 가능한 시간·난수 경계와 생성 정책을 주입받는다.
     *
     * 보안 주의:
     * 허용 경로 원본이 나중에 변경되어 검증 결과가 달라지지 않도록 생성 시 복사한다.
     */
    public NotionOAuthAttemptFactory(
            Clock clock,
            OAuthStateGenerator stateGenerator,
            Duration attemptTtl,
            Set<String> allowedReturnPaths
    ) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.stateGenerator = Objects.requireNonNull(stateGenerator, "stateGenerator");
        this.attemptTtl = Objects.requireNonNull(attemptTtl, "attemptTtl");
        if (attemptTtl.isZero() || attemptTtl.isNegative()) {
            throw new IllegalArgumentException("attemptTtl은 0초보다 커야 합니다.");
        }
        if (allowedReturnPaths == null || allowedReturnPaths.isEmpty()) {
            throw new IllegalArgumentException("allowedReturnPaths는 하나 이상 필요합니다.");
        }
        this.allowedReturnPaths = Set.copyOf(allowedReturnPaths);
    }

    /**
     * 사용자 ID와 정확히 허용된 복귀 경로로 새 OAuth 시도를 만든다.
     *
     * 처리 흐름:
     * 1. returnPath가 허용 목록에 정확히 존재하는지 확인한다.
     * 2. 주입된 generator에서 새 state를 받는다.
     * 3. Clock의 현재 시각에 TTL을 더해 만료 시각을 정한다.
     */
    public NotionOAuthAttempt create(long userId, long workspaceId, String returnPath) {
        if (!allowedReturnPaths.contains(returnPath)) {
            throw new InvalidNotionOAuthReturnPathException();
        }
        Instant createdAt = clock.instant();
        return new NotionOAuthAttempt(
                stateGenerator.generate(),
                userId,
                workspaceId,
                returnPath,
                createdAt,
                createdAt.plus(attemptTtl)
        );
    }
}
