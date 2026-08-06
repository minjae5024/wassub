package com.sixmen.backend.agent.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * EC2 에이전트가 60초 간격으로 보내는 시스템 메트릭 한 샘플.
 *
 * <p>컨테이너 목록은 여기 담지 않는다 — 거의 변하지 않는 값이라 시계열로 쌓으면
 * 같은 JSON이 반복 적재된다. {@code workspaces.agent_containers}에 최신 스냅샷만
 * 덮어쓴다.
 *
 * <p>네트워크는 에이전트가 보낸 <b>누적 바이트</b>를 그대로 저장한다. 초당 속도로
 * 바꾸는 계산은 조회 시점에 인접 샘플을 비교해서 한다 — 에이전트를 무상태로
 * 유지하기 위해서다(재시작·전송 실패가 있어도 기준점이 깨지지 않는다).
 */
@Entity
@Table(
        name = "agent_metrics",
        indexes = @Index(
                name = "idx_agent_metrics_workspace_collected",
                columnList = "workspace_id, collected_at DESC"
        )
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgentMetric {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    /** 에이전트가 생성한 샘플 ID. 재시도로 같은 샘플이 두 번 도착했을 때의 판별 근거. */
    @Column(name = "sample_id", length = 36)
    private String sampleId;

    @Column(name = "collected_at", nullable = false)
    private Instant collectedAt;

    @Column(name = "cpu_percent")
    private Double cpuPercent;

    @Column(name = "logical_cpu_count")
    private Integer logicalCpuCount;

    @Column(name = "memory_used_percent")
    private Double memoryUsedPercent;

    @Column(name = "disk_used_percent")
    private Double diskUsedPercent;

    @Column(name = "network_rx_bytes_total")
    private Long networkRxBytesTotal;

    @Column(name = "network_tx_bytes_total")
    private Long networkTxBytesTotal;

    @Column(name = "load1")
    private Double load1;

    @Column(name = "load5")
    private Double load5;

    @Column(name = "load15")
    private Double load15;

    @Column(name = "uptime_seconds")
    private Long uptimeSeconds;

    /** 헬스체크 HTTP 상태 코드. 미설정 또는 대상이 죽었으면 null. */
    @Column(name = "health_status_code")
    private Integer healthStatusCode;

    @Column(name = "health_latency_ms")
    private Integer healthLatencyMs;

    @Column(name = "agent_version", length = 20)
    private String agentVersion;

    @Builder
    private AgentMetric(Long workspaceId, String sampleId, Instant collectedAt, Double cpuPercent,
                        Integer logicalCpuCount, Double memoryUsedPercent, Double diskUsedPercent,
                        Long networkRxBytesTotal, Long networkTxBytesTotal, Double load1,
                        Double load5, Double load15, Long uptimeSeconds, Integer healthStatusCode,
                        Integer healthLatencyMs, String agentVersion) {
        this.workspaceId = workspaceId;
        this.sampleId = sampleId;
        this.collectedAt = collectedAt;
        this.cpuPercent = cpuPercent;
        this.logicalCpuCount = logicalCpuCount;
        this.memoryUsedPercent = memoryUsedPercent;
        this.diskUsedPercent = diskUsedPercent;
        this.networkRxBytesTotal = networkRxBytesTotal;
        this.networkTxBytesTotal = networkTxBytesTotal;
        this.load1 = load1;
        this.load5 = load5;
        this.load15 = load15;
        this.uptimeSeconds = uptimeSeconds;
        this.healthStatusCode = healthStatusCode;
        this.healthLatencyMs = healthLatencyMs;
        this.agentVersion = agentVersion;
    }
}
