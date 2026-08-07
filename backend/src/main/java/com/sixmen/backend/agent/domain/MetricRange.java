package com.sixmen.backend.agent.domain;

import java.time.Duration;
import java.util.Arrays;

/**
 * 조회 시간 범위와 그래프 버킷 크기의 매핑.
 *
 * <p>60초 간격 수집이므로 30분=30포인트, 1시간=60포인트, 24시간=144포인트가 된다.
 * 24시간에 1분 버킷을 쓰면 1,440포인트라 그래프가 뭉개지므로 10분으로 묶는다.
 * 7일(1시간 버킷)이 필요해지면 여기에 상수를 한 줄 추가하면 켜진다 — 조회·집계
 * 코드는 버킷 크기를 이 enum에서 읽으므로 손대지 않는다.
 */
public enum MetricRange {

    THIRTY_MINUTES("30m", Duration.ofMinutes(30), Duration.ofMinutes(1)),
    ONE_HOUR("1h", Duration.ofHours(1), Duration.ofMinutes(1)),
    TWENTY_FOUR_HOURS("24h", Duration.ofHours(24), Duration.ofMinutes(10));

    private final String code;
    private final Duration window;
    private final Duration bucket;

    MetricRange(String code, Duration window, Duration bucket) {
        this.code = code;
        this.window = window;
        this.bucket = bucket;
    }

    public String code() {
        return code;
    }

    public Duration window() {
        return window;
    }

    public Duration bucket() {
        return bucket;
    }

    public static MetricRange from(String code) {
        return Arrays.stream(values())
                .filter(range -> range.code.equalsIgnoreCase(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "지원하지 않는 range입니다: " + code));
    }
}
