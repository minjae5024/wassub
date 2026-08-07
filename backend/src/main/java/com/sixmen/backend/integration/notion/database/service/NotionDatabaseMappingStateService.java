package com.sixmen.backend.integration.notion.database.service;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseFailureCode;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Notion Database 외부 작업 전후의 매핑 상태만 짧은 트랜잭션으로 변경한다.
 *
 * <p>외부 Notion API는 이 Service에서 호출하지 않는다. {@link #prepare(Long, String)}는 팀 row를
 * 잠가 작업 목록만 준비하고, {@link #claim(Long)}이 개별 row를 외부 호출 직전에 선점한다. orchestration은
 * 각 짧은 트랜잭션이 끝난 뒤 외부 호출을 수행하고 결과 기록 method를 다시 독립 트랜잭션으로 호출한다.
 */
@Service
public class NotionDatabaseMappingStateService {

    private static final Duration CREATING_LEASE = Duration.ofMinutes(10);

    private final WorkspaceRepository workspaceRepository;
    private final NotionDatabaseMappingRepository mappingRepository;
    private final Clock clock;

    public NotionDatabaseMappingStateService(
            WorkspaceRepository workspaceRepository,
            NotionDatabaseMappingRepository mappingRepository,
            Clock clock
    ) {
        this.workspaceRepository = Objects.requireNonNull(workspaceRepository, "workspaceRepository는 필수입니다.");
        this.mappingRepository = Objects.requireNonNull(mappingRepository, "mappingRepository는 필수입니다.");
        this.clock = Objects.requireNonNull(clock, "clock은 필수입니다.");
    }

    /**
     * 팀의 네 고정 목적을 enum 순서로 반환하고 누락 목적은 PENDING으로만 등록한다.
     *
     * <p>같은 팀의 경쟁 요청은 팀 row 비관적 잠금에서 직렬화된다. 기존 parent가 다르거나 아직
     * lease가 유효한 CREATING 행이 있으면 외부 중복 생성을 막기 위해 아무 상태도 바꾸지 않고 409로
     * 거부한다. 만료 행은 databaseId 유무에 따라 조회 재개 또는 수동 조정 필요 상태로 복구한다.
     */
    @Transactional
    public List<NotionDatabaseWorkItem> prepare(Long workspaceId, String parentPageId) {
        requirePositive(workspaceId, "workspaceId");
        String normalizedParentPageId = requireText(parentPageId, "parentPageId");
        workspaceRepository.findByIdForUpdate(workspaceId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Workspace를 찾을 수 없습니다."));

        // ponytail: 모든 prepare 경로는 Workspace → 목적 순서 매핑 잠금으로 고정해 결과 기록과 교착·stale overwrite를 막는다.
        List<NotionDatabaseMapping> existingMappings = mappingRepository
                .findAllByWorkspaceIdForUpdateOrderByPurpose(workspaceId);
        if (existingMappings.stream().anyMatch(mapping ->
                !mapping.getParentPageId().equals(normalizedParentPageId))) {
            throw new BusinessException(HttpStatus.CONFLICT, "기존 Database와 parentPageId가 다릅니다.");
        }
        if (existingMappings.stream().anyMatch(mapping ->
                mapping.isCreatingLeaseActive(clock, CREATING_LEASE))) {
            throw new BusinessException(HttpStatus.CONFLICT, "이미 생성 중인 Database 매핑이 있습니다.");
        }

        existingMappings.stream()
                .filter(mapping -> mapping.getStatus() == NotionDatabaseMappingStatus.CREATING)
                .forEach(mapping -> {
                    // ponytail: databaseId가 없으면 POST 성공 여부를 판별할 수 없으므로 자동 생성 경로로 되돌리지 않는다.
                    if (mapping.getDatabaseId() == null) {
                        mapping.requireReconciliation(clock);
                    } else {
                        mapping.expireForRetrieveRetry(clock);
                    }
                });

        Map<NotionDatabasePurpose, NotionDatabaseMapping> byPurpose = new EnumMap<>(NotionDatabasePurpose.class);
        existingMappings.forEach(mapping -> byPurpose.put(mapping.getPurpose(), mapping));

        // ponytail: enum 선언 순서는 외부 bootstrap 순서 계약이다. DB 반환 순서에 기대지 않고 매번 그 순서로 재조립한다.
        List<NotionDatabaseMapping> orderedMappings = java.util.Arrays.stream(NotionDatabasePurpose.values())
                .map(purpose -> prepareMapping(
                        byPurpose.get(purpose), workspaceId, purpose, normalizedParentPageId))
                .toList();
        return mappingRepository.saveAllAndFlush(orderedMappings).stream()
                .map(NotionDatabaseMappingStateService::toWorkItem)
                .toList();
    }

    /** PENDING 또는 FAILED 매핑 row를 잠근 뒤 CREATING으로 선점하고 최신 작업 snapshot을 반환한다. */
    @Transactional
    public NotionDatabaseWorkItem claim(Long mappingId) {
        NotionDatabaseMapping mapping = requireMapping(mappingId);
        mapping.claim(clock);
        mappingRepository.saveAndFlush(mapping);
        return toWorkItem(mapping);
    }

    /** 결과가 불명확한 CREATING 매핑을 잠근 뒤 자동 POST가 금지되는 조정 필요 상태로 전환한다. */
    @Transactional
    public void requireReconciliation(Long mappingId) {
        NotionDatabaseMapping mapping = requireMapping(mappingId);
        mapping.requireReconciliation(clock);
        mappingRepository.saveAndFlush(mapping);
    }

    /** Database 생성 결과의 databaseId만 먼저 기록해 후속 단계 실패 시 새 Database 생성을 피한다. */
    @Transactional
    public void recordDatabaseId(Long mappingId, String databaseId) {
        NotionDatabaseMapping mapping = requireMapping(mappingId);
        mapping.recordDatabaseId(databaseId, clock);
        mappingRepository.saveAndFlush(mapping);
    }

    /** Data Source와 URL까지 확보된 CREATING 매핑을 ACTIVE로 확정한다. */
    @Transactional
    public void activate(Long mappingId, String dataSourceId, String url) {
        NotionDatabaseMapping mapping = requireMapping(mappingId);
        mapping.activate(dataSourceId, url, clock);
        mappingRepository.saveAndFlush(mapping);
    }

    /** 외부 작업 실패를 분류해 저장하되 기존 databaseId는 다음 재시도에 사용하도록 보존한다. */
    @Transactional
    public void fail(Long mappingId, NotionDatabaseFailureCode failureCode) {
        NotionDatabaseMapping mapping = requireMapping(mappingId);
        mapping.fail(failureCode, clock);
        mappingRepository.saveAndFlush(mapping);
    }

    private NotionDatabaseMapping prepareMapping(
            NotionDatabaseMapping existing,
            Long workspaceId,
            NotionDatabasePurpose purpose,
            String parentPageId
    ) {
        if (existing == null) {
            return NotionDatabaseMapping.create(workspaceId, purpose, parentPageId, clock);
        }
        return existing;
    }

    private NotionDatabaseMapping requireMapping(Long mappingId) {
        requirePositive(mappingId, "mappingId");
        // ponytail: 외부 결과 기록은 서로 다른 짧은 트랜잭션에서 도착하므로 row lock 뒤 최신 식별자와 상태를 읽어야 stale overwrite를 막는다.
        return mappingRepository.findByIdForUpdate(mappingId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Database 매핑을 찾을 수 없습니다."));
    }

    private static NotionDatabaseWorkItem toWorkItem(NotionDatabaseMapping mapping) {
        return new NotionDatabaseWorkItem(mapping.getId(), mapping.getPurpose(), mapping.getStatus(),
                mapping.getParentPageId(), mapping.getDatabaseId(), mapping.getDataSourceId(), mapping.getUrl());
    }

    private static void requirePositive(Long value, String field) {
        if (value == null || value <= 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, field + "는 양수여야 합니다.");
        }
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, field + "는 비어 있을 수 없습니다.");
        }
        String normalized = value.trim();
        if (normalized.length() > 255) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, field + " 길이는 255자를 초과할 수 없습니다.");
        }
        return normalized;
    }
}
