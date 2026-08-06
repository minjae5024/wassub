package com.sixmen.backend.agent.service;

import com.sixmen.backend.agent.domain.AgentMetric;
import com.sixmen.backend.agent.domain.AgentStatus;
import com.sixmen.backend.agent.domain.MetricRange;
import com.sixmen.backend.agent.dto.AgentMetricsResponse;
import com.sixmen.backend.agent.repository.AgentMetricRepository;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 대시보드 조회용 버킷 집계. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentMetricQueryService {

    private final AgentMetricRepository metricRepository;
    private final WorkspaceRepository workspaceRepository;

    public AgentMetricsResponse metrics(Long workspaceId, MetricRange range) {
        Workspace workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "Workspace를 찾을 수 없습니다."));

        Instant now = Instant.now();
        List<AgentMetric> samples = metricRepository.findRange(
                workspaceId, now.minus(range.window()));

        return new AgentMetricsResponse(
                range.code(),
                AgentStatus.of(workspace.getAgentLastSeenAt(), now),
                workspace.getAgentLastSeenAt(),
                latestNonNull(samples, AgentMetric::getLogicalCpuCount),
                latestNonNull(samples, AgentMetric::getUptimeSeconds),
                toHost(workspace.getAgentHostInfo()),
                toPoints(samples, range),
                toContainers(workspace.getAgentContainers())
        );
    }

    /**
     * 가장 최근 샘플부터 거슬러 올라가 처음 만나는 non-null 값을 쓴다.
     *
     * <p>마지막 샘플만 보면 그 한 건에서 항목 수집이 실패했을 때(에이전트는 부분 실패를
     * 허용한다) 화면의 코어 수·uptime이 사라진다. 거의 변하지 않는 값이므로 직전 값을
     * 쓰는 것이 정확하다.
     */
    private <T> T latestNonNull(List<AgentMetric> samples, Function<AgentMetric, T> getter) {
        for (int i = samples.size() - 1; i >= 0; i--) {
            T value = getter.apply(samples.get(i));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    /**
     * 샘플을 버킷 단위로 묶어 평균을 낸다.
     *
     * <p>버킷 경계에 정렬하므로 에이전트가 재시작해 샘플이 촘촘하거나 겹쳐도 포인트
     * 수가 일정하다 — 그래프가 흔들리지 않는다.
     */
    private List<AgentMetricsResponse.Point> toPoints(List<AgentMetric> samples, MetricRange range) {
        long bucketSeconds = range.bucket().getSeconds();
        Map<Instant, List<AgentMetric>> buckets = new LinkedHashMap<>();
        for (AgentMetric sample : samples) {
            long epoch = sample.getCollectedAt().getEpochSecond();
            Instant bucket = Instant.ofEpochSecond(epoch - Math.floorMod(epoch, bucketSeconds));
            buckets.computeIfAbsent(bucket, key -> new ArrayList<>()).add(sample);
        }

        List<AgentMetricsResponse.Point> points = new ArrayList<>(buckets.size());
        Instant previousBucket = null;
        Long previousRx = null;
        Long previousTx = null;

        for (Map.Entry<Instant, List<AgentMetric>> entry : buckets.entrySet()) {
            List<AgentMetric> group = entry.getValue();

            // 누적 카운터는 평균이 아니라 버킷의 마지막 값을 기준으로 차분한다.
            AgentMetric last = group.stream()
                    .max(Comparator.comparing(AgentMetric::getCollectedAt))
                    .orElseThrow();

            Double rxRate = rate(previousRx, last.getNetworkRxBytesTotal(), previousBucket, entry.getKey());
            Double txRate = rate(previousTx, last.getNetworkTxBytesTotal(), previousBucket, entry.getKey());

            points.add(new AgentMetricsResponse.Point(
                    entry.getKey(),
                    average(group, AgentMetric::getCpuPercent),
                    average(group, AgentMetric::getMemoryUsedPercent),
                    average(group, AgentMetric::getDiskUsedPercent),
                    average(group, AgentMetric::getLoad1),
                    average(group, AgentMetric::getLoad5),
                    average(group, AgentMetric::getLoad15),
                    rxRate,
                    txRate,
                    last.getHealthStatusCode(),
                    last.getHealthLatencyMs()
            ));

            previousBucket = entry.getKey();
            previousRx = last.getNetworkRxBytesTotal();
            previousTx = last.getNetworkTxBytesTotal();
        }
        return points;
    }

    /**
     * 누적 바이트 두 개를 초당 속도로 바꾼다. 첫 버킷은 기준점이 없어 null이다.
     *
     * <p>재부팅하면 카운터가 0으로 돌아가 차분이 음수가 되므로 그때도 null을 준다 —
     * 음수 속도를 그래프에 그리는 것보다 구간을 비우는 것이 정확하다.
     */
    private Double rate(Long previous, Long current, Instant previousBucket, Instant currentBucket) {
        if (previous == null || current == null || previousBucket == null) {
            return null;
        }
        long deltaBytes = current - previous;
        long deltaSeconds = currentBucket.getEpochSecond() - previousBucket.getEpochSecond();
        if (deltaBytes < 0 || deltaSeconds <= 0) {
            return null;
        }
        return (double) deltaBytes / deltaSeconds;
    }

    private Double average(List<AgentMetric> group, Function<AgentMetric, Double> getter) {
        OptionalDouble avg = group.stream()
                .map(getter)
                .filter(value -> value != null)
                .mapToDouble(Double::doubleValue)
                .average();
        return avg.isPresent() ? avg.getAsDouble() : null;
    }

    private List<AgentMetricsResponse.Container> toContainers(List<Map<String, Object>> snapshot) {
        if (snapshot == null) {
            return List.of();
        }
        return snapshot.stream()
                .map(row -> new AgentMetricsResponse.Container(
                        text(row.get("name")),
                        text(row.get("state")),
                        text(row.get("status")),
                        text(row.get("image")),
                        text(row.get("ports")),
                        epochSeconds(row.get("createdAt"))
                ))
                .toList();
    }

    private AgentMetricsResponse.Host toHost(Map<String, Object> snapshot) {
        if (snapshot == null) {
            return null;
        }
        return new AgentMetricsResponse.Host(
                text(snapshot.get("hostname")),
                text(snapshot.get("os")),
                text(snapshot.get("platform")),
                text(snapshot.get("platformVersion")),
                text(snapshot.get("kernelVersion")),
                text(snapshot.get("kernelArch")),
                text(snapshot.get("virtualization")),
                number(snapshot.get("processCount")),
                text(snapshot.get("cpuModel")),
                number(snapshot.get("memoryTotalBytes")),
                number(snapshot.get("diskTotalBytes")),
                text(snapshot.get("diskFstype"))
        );
    }

    private String text(Object value) {
        return value == null ? null : value.toString();
    }

    /**
     * jsonb에서 읽은 수치를 Long으로 맞춘다. Jackson이 크기에 따라 Integer/Long/
     * BigInteger 중 무엇으로 역직렬화할지 달라지므로 캐스팅하지 않고 Number로 받는다.
     */
    private Long number(Object value) {
        return value instanceof Number n ? n.longValue() : null;
    }

    /** 에이전트가 보낸 unix 초를 Instant로 바꾼다. 0/누락은 "모름"이라 null이다. */
    private Instant epochSeconds(Object value) {
        Long seconds = number(value);
        return seconds == null || seconds <= 0 ? null : Instant.ofEpochSecond(seconds);
    }
}
