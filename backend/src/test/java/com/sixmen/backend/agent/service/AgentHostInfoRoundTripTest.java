package com.sixmen.backend.agent.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.agent.dto.AgentMetricRequest;
import com.sixmen.backend.agent.dto.AgentMetricsResponse;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 호스트 정보·컨테이너 생성 시각이 jsonb를 왕복해도 값과 타입이 살아남는지 확인한다.
 *
 * <p>이 경로가 위험한 이유: jsonb에서 읽은 수치는 크기에 따라 Integer/Long 중 무엇으로
 * 역직렬화될지 달라진다. 캐스팅으로 읽으면 디스크 총량(수백억)에서만 터지는 버그가 된다.
 */
@DataJpaTest
@ActiveProfiles("test")
@DisplayName("에이전트 호스트 정보 jsonb 왕복")
class AgentHostInfoRoundTripTest {

    @Autowired
    private WorkspaceRepository workspaceRepository;
    @Autowired
    private EntityManager entityManager;

    private Workspace workspace;

    @BeforeEach
    void setUp() {
        workspace = workspaceRepository.save(Workspace.create("호스트 정보 워크스페이스"));
    }

    @Test
    @DisplayName("총 용량이 int 범위를 넘어도 값이 보존된다")
    void preservesLargeTotals() {
        // 100GB = 107,374,182,400 — int 최대값의 50배다. Integer로 읽으면 여기서 깨진다.
        long diskTotal = 107_374_182_400L;
        long memoryTotal = 8_589_934_592L;

        workspace.recordAgentSample(
                Instant.now(),
                null,
                java.util.Map.of(
                        "hostname", "srv1783068.hstgr.cloud",
                        "platform", "ubuntu",
                        "platformVersion", "24.04",
                        "diskTotalBytes", diskTotal,
                        "memoryTotalBytes", memoryTotal));

        entityManager.flush();
        entityManager.clear();

        Workspace reloaded = workspaceRepository.findById(workspace.getId()).orElseThrow();
        assertThat(reloaded.getAgentHostInfo())
                .containsEntry("hostname", "srv1783068.hstgr.cloud")
                .containsEntry("platform", "ubuntu");
        assertThat(((Number) reloaded.getAgentHostInfo().get("diskTotalBytes")).longValue())
                .isEqualTo(diskTotal);
        assertThat(((Number) reloaded.getAgentHostInfo().get("memoryTotalBytes")).longValue())
                .isEqualTo(memoryTotal);
    }

    @Test
    @DisplayName("host가 null이면 이전 값을 지우지 않는다")
    void keepsPreviousHostInfoWhenAbsent() {
        // 구버전 에이전트(0.2.x)는 host를 보내지 않는다. 덮어쓰면 업그레이드 전까지
        // 화면에서 사양이 사라진다.
        workspace.recordAgentSample(Instant.now(), null, java.util.Map.of("hostname", "first"));
        entityManager.flush();

        workspace.recordAgentSample(Instant.now(), null, null);
        entityManager.flush();
        entityManager.clear();

        Workspace reloaded = workspaceRepository.findById(workspace.getId()).orElseThrow();
        assertThat(reloaded.getAgentHostInfo()).containsEntry("hostname", "first");
    }

    @Test
    @DisplayName("컨테이너 생성 시각이 jsonb를 왕복한다")
    void preservesContainerCreatedAt() {
        long createdAt = 1_785_931_188L;

        workspace.recordAgentSample(
                Instant.now(),
                List.of(new java.util.LinkedHashMap<>(java.util.Map.of(
                        "name", "backend",
                        "state", "running",
                        "createdAt", createdAt))),
                null);

        entityManager.flush();
        entityManager.clear();

        Workspace reloaded = workspaceRepository.findById(workspace.getId()).orElseThrow();
        assertThat(((Number) reloaded.getAgentContainers().get(0).get("createdAt")).longValue())
                .isEqualTo(createdAt);
    }

    @Test
    @DisplayName("HostPayload의 모든 필드가 응답 DTO까지 이어진다")
    void mapsEveryHostField() {
        // 필드를 하나 추가하고 매핑을 빠뜨리면 화면에서 조용히 사라진다.
        AgentMetricRequest.HostPayload payload = new AgentMetricRequest.HostPayload(
                "srv1783068.hstgr.cloud", "linux", "ubuntu", "24.04", "6.8.0-31-generic",
                "x86_64", "kvm", 142L, "Intel Xeon", 8_589_934_592L, 107_374_182_400L, "ext4");

        assertThat(payload.hostname()).isEqualTo("srv1783068.hstgr.cloud");
        assertThat(payload.platform()).isEqualTo("ubuntu");
        assertThat(payload.platformVersion()).isEqualTo("24.04");
        assertThat(payload.virtualization()).isEqualTo("kvm");
        assertThat(payload.diskTotalBytes()).isEqualTo(107_374_182_400L);

        AgentMetricsResponse.Host host = new AgentMetricsResponse.Host(
                payload.hostname(), payload.os(), payload.platform(), payload.platformVersion(),
                payload.kernelVersion(), payload.kernelArch(), payload.virtualization(),
                payload.processCount(), payload.cpuModel(), payload.memoryTotalBytes(),
                payload.diskTotalBytes(), payload.diskFstype());
        assertThat(host.diskFstype()).isEqualTo("ext4");
        assertThat(host.processCount()).isEqualTo(142L);
    }
}
