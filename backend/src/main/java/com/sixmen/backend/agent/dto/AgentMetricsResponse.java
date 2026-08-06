package com.sixmen.backend.agent.dto;

import com.sixmen.backend.agent.domain.AgentStatus;
import java.time.Instant;
import java.util.List;

/**
 * 대시보드 조회 응답. 그래프 시계열과 현재 상태를 한 번에 준다 —
 * 화면이 항상 둘을 함께 필요로 하므로 요청을 나누지 않는다.
 */
public record AgentMetricsResponse(
        String range,
        AgentStatus status,
        Instant lastSeenAt,
        Integer logicalCpuCount,
        Long uptimeSeconds,
        Host host,
        List<Point> points,
        List<Container> containers
) {

    /**
     * 호스트 사양·신원. 퍼센트 지표만으로는 알 수 없는 총량을 함께 준다 —
     * "디스크 82%"의 심각도는 전체 용량에 따라 달라진다.
     */
    public record Host(
            String hostname,
            String os,
            String platform,
            String platformVersion,
            String kernelVersion,
            String kernelArch,
            String virtualization,
            Long processCount,
            String cpuModel,
            Long memoryTotalBytes,
            Long diskTotalBytes,
            String diskFstype
    ) {
    }

    /**
     * 버킷 하나. 네트워크는 누적값이 아니라 <b>초당 바이트</b>로 환산된 값이며,
     * 직전 버킷이 없는 첫 포인트는 기준점이 없어 null이다.
     */
    public record Point(
            Instant bucket,
            Double cpuPercent,
            Double memoryUsedPercent,
            Double diskUsedPercent,
            Double load1,
            Double load5,
            Double load15,
            Double networkRxBytesPerSec,
            Double networkTxBytesPerSec,
            Integer healthStatusCode,
            Integer healthLatencyMs
    ) {
    }

    /** @param createdAt 컨테이너 생성 시각 = 배포 시각. 차트의 배포 마커 근거다. */
    public record Container(
            String name,
            String state,
            String status,
            String image,
            String ports,
            Instant createdAt
    ) {
    }
}
