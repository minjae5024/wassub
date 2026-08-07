package com.sixmen.backend.agent.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * 에이전트 연결 상태.
 *
 * <p>별도 하트비트 엔드포인트를 두지 않는다 — 60초 주기 메트릭 자체가 하트비트다.
 * 마지막 수신 시각 하나로 "설치했는지"와 "살아 있는지"를 모두 판정한다.
 */
public enum AgentStatus {

    /** 아직 메트릭이 한 번도 오지 않음 = 설치 대기. */
    PENDING,

    /** 최근 수신됨. */
    HEALTHY,

    /** 마지막 수신이 임계값보다 오래됨. */
    DISCONNECTED;

    /** 60초 간격 × 2회 놓침 + 여유. */
    private static final Duration STALE_AFTER = Duration.ofMinutes(3);

    public static AgentStatus of(Instant lastSeenAt, Instant now) {
        if (lastSeenAt == null) {
            return PENDING;
        }
        return lastSeenAt.isBefore(now.minus(STALE_AFTER)) ? DISCONNECTED : HEALTHY;
    }
}
