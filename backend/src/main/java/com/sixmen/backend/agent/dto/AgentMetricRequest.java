package com.sixmen.backend.agent.dto;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;

/**
 * 에이전트가 보내는 메트릭 페이로드.
 *
 * <p><b>workspaceId 필드가 없다.</b> 워크스페이스는 Authorization 헤더의 토큰으로만
 * 판정한다 — body에 담게 하면 토큰 소유자가 남의 워크스페이스에 데이터를 밀어넣을
 * 수 있다.
 *
 * <p>개별 지표는 nullable이다. 에이전트가 항목별 부분 실패를 허용하므로(한 지표가
 * 실패해도 나머지는 전송) 일부가 비어 있어도 샘플을 받아 저장한다.
 */
public record AgentMetricRequest(
        String sampleId,
        String agentVersion,
        @NotNull Instant collectedAt,
        Double cpuPercent,
        Integer logicalCpuCount,
        Double memoryUsedPercent,
        Double diskUsedPercent,
        Long networkRxBytesTotal,
        Long networkTxBytesTotal,
        Double load1,
        Double load5,
        Double load15,
        Long uptimeSeconds,
        Integer healthStatusCode,
        Integer healthLatencyMs,
        HostPayload host,
        List<ContainerPayload> containers
) {

    /**
     * 호스트 사양·신원. 거의 변하지 않지만 매 샘플에 실려 온다(에이전트 무상태 유지).
     * 시계열로 쌓지 않고 {@code workspaces.agent_host_info}에 최신 값만 덮어쓴다 —
     * 컨테이너 스냅샷과 같은 판단이다.
     */
    public record HostPayload(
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

    public record ContainerPayload(
            String name,
            String state,
            String status,
            String image,
            String ports,
            Long createdAt
    ) {
    }
}
