package com.sixmen.backend.agent.repository;

import com.sixmen.backend.agent.domain.AgentMetric;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AgentMetricRepository extends JpaRepository<AgentMetric, Long> {

    /**
     * range 구간의 샘플을 시간 순으로 조회한다.
     *
     * <p>버킷 집계를 SQL {@code date_trunc}로 하지 않는 이유: 최대 range가 24시간
     * (60초 간격 = 1,440행)이고, 행이 좁은 데다 인덱스
     * {@code (workspace_id, collected_at DESC)}가 이 스캔을 그대로 커버한다. 이
     * 리포에는 native query 선례가 없어 H2 테스트 호환을 새로 검증해야 하므로,
     * 1,440행을 Java에서 그룹핑하는 것이 더 짧고 안전하다. 7일(10,080행)로 늘릴
     * 때 {@code date_trunc} native query를 검토한다 — 버킷 크기가 코드
     * ({@code MetricRange})에 있으므로 호출부는 그대로다.
     */
    @Query("""
            select metric from AgentMetric metric
            where metric.workspaceId = :workspaceId
              and metric.collectedAt >= :from
            order by metric.collectedAt asc
            """)
    List<AgentMetric> findRange(
            @Param("workspaceId") Long workspaceId,
            @Param("from") Instant from
    );

    void deleteByWorkspaceId(Long workspaceId);
}
