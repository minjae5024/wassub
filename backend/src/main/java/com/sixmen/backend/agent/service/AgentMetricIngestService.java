package com.sixmen.backend.agent.service;

import com.sixmen.backend.agent.domain.AgentMetric;
import com.sixmen.backend.agent.dto.AgentMetricRequest;
import com.sixmen.backend.agent.repository.AgentMetricRepository;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 에이전트가 보낸 샘플을 적재한다.
 *
 * <p>저장 방식이 둘로 갈린다 — 숫자 시계열은 {@code agent_metrics}에 INSERT하고,
 * 컨테이너 목록은 {@code workspaces.agent_containers}에 UPDATE로 덮어쓴다.
 * 컨테이너는 거의 변하지 않아서 시계열로 쌓으면 같은 JSON이 반복 적재된다.
 */
@Service
@RequiredArgsConstructor
public class AgentMetricIngestService {

    private final AgentMetricRepository metricRepository;
    private final WorkspaceRepository workspaceRepository;

    @Transactional
    public void ingest(Long workspaceId, AgentMetricRequest request) {
        Workspace workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "Workspace를 찾을 수 없습니다."));

        metricRepository.save(AgentMetric.builder()
                .workspaceId(workspaceId)
                .sampleId(request.sampleId())
                .collectedAt(request.collectedAt())
                .cpuPercent(request.cpuPercent())
                .logicalCpuCount(request.logicalCpuCount())
                .memoryUsedPercent(request.memoryUsedPercent())
                .diskUsedPercent(request.diskUsedPercent())
                .networkRxBytesTotal(request.networkRxBytesTotal())
                .networkTxBytesTotal(request.networkTxBytesTotal())
                .load1(request.load1())
                .load5(request.load5())
                .load15(request.load15())
                .uptimeSeconds(request.uptimeSeconds())
                .healthStatusCode(request.healthStatusCode())
                .healthLatencyMs(request.healthLatencyMs())
                .agentVersion(request.agentVersion())
                .build());

        workspace.recordAgentSample(
                request.collectedAt(),
                toSnapshot(request.containers()),
                toHostInfo(request.host()));
    }

    /**
     * 호스트 정보를 jsonb에 저장할 Map으로 바꾼다. 구버전 에이전트는 host를 보내지
     * 않으므로 null이면 그대로 넘겨 기존 값을 유지시킨다.
     */
    private Map<String, Object> toHostInfo(AgentMetricRequest.HostPayload host) {
        if (host == null) {
            return null;
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("hostname", host.hostname());
        row.put("os", host.os());
        row.put("platform", host.platform());
        row.put("platformVersion", host.platformVersion());
        row.put("kernelVersion", host.kernelVersion());
        row.put("kernelArch", host.kernelArch());
        row.put("virtualization", host.virtualization());
        row.put("processCount", host.processCount());
        row.put("cpuModel", host.cpuModel());
        row.put("memoryTotalBytes", host.memoryTotalBytes());
        row.put("diskTotalBytes", host.diskTotalBytes());
        row.put("diskFstype", host.diskFstype());
        return row;
    }

    /**
     * 컨테이너 페이로드를 jsonb에 저장할 Map 목록으로 바꾼다.
     *
     * <p>수신한 필드만 그대로 옮긴다 — 여기서 형태를 바꾸면 조회 쪽 파싱과 어긋난다.
     */
    private List<Map<String, Object>> toSnapshot(List<AgentMetricRequest.ContainerPayload> containers) {
        if (containers == null) {
            return null;
        }
        return containers.stream()
                .map(container -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", container.name());
                    row.put("state", container.state());
                    row.put("status", container.status());
                    row.put("image", container.image());
                    row.put("ports", container.ports());
                    // 컨테이너가 만들어진 시각 = 배포된 시각이다. 차트에 배포 마커를
                    // 찍는 근거가 된다.
                    row.put("createdAt", container.createdAt());
                    return row;
                })
                .toList();
    }
}
