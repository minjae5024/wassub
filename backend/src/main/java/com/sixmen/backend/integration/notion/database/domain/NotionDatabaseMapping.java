package com.sixmen.backend.integration.notion.database.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 한 Workspace의 고정 목적 Database와 외부 Notion resource 식별자를 연결한다.
 *
 * <p>외부 API 호출은 이 Entity의 트랜잭션 밖에서 수행한다. Entity는 CREATING 선점과 그 결과만
 * 짧게 기록하며, 모든 상태 변경을 명명된 domain method로 제한해 중단 후 재개 지점을 보존한다.
 */
@Entity
@Table(
        name = "notion_database_mappings",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_notion_database_mapping_workspace_purpose",
                columnNames = {"workspace_id", "purpose"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotionDatabaseMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 64)
    private NotionDatabasePurpose purpose;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 64)
    private NotionDatabaseMappingStatus status;

    @Column(nullable = false, length = 255)
    private String parentPageId;

    @Column(nullable = false, length = 2000)
    private String title;

    @Column(length = 255)
    private String databaseId;

    @Column(length = 255)
    private String dataSourceId;

    @Column(length = 2048)
    private String url;

    @Enumerated(EnumType.STRING)
    @Column(length = 64)
    private NotionDatabaseFailureCode failureCode;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    private NotionDatabaseMapping(
            Long workspaceId,
            NotionDatabasePurpose purpose,
            String parentPageId,
            Clock clock
    ) {
        this.workspaceId = requirePositive(workspaceId, "workspaceId");
        this.purpose = Objects.requireNonNull(purpose, "purpose는 필수입니다.");
        this.parentPageId = requireText(parentPageId, 255, "parentPageId");
        this.title = requireText(purpose.databaseTitle(), 2000, "title");
        this.status = NotionDatabaseMappingStatus.PENDING;
        Instant now = now(clock);
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** 누락 목적을 PENDING으로 등록하고 주입된 Clock으로 생성 시각을 기록한다. */
    public static NotionDatabaseMapping create(
            Long workspaceId,
            NotionDatabasePurpose purpose,
            String parentPageId,
            Clock clock
    ) {
        return new NotionDatabaseMapping(workspaceId, purpose, parentPageId, clock);
    }

    /** PENDING 또는 FAILED 작업을 선점하되 이미 저장된 외부 resource 정보는 그대로 보존한다. */
    public void claim(Clock clock) {
        if (status != NotionDatabaseMappingStatus.PENDING
                && status != NotionDatabaseMappingStatus.FAILED) {
            throw new IllegalStateException("PENDING 또는 FAILED 매핑만 선점할 수 있습니다.");
        }
        status = NotionDatabaseMappingStatus.CREATING;
        failureCode = null;
        updatedAt = now(clock);
    }

    /** databaseId가 확인된 만료 선점을 FAILED로 풀어 다음 실행이 POST 없이 조회부터 재개하게 한다. */
    public void expireForRetrieveRetry(Clock clock) {
        requireStatus(NotionDatabaseMappingStatus.CREATING, "CREATING 매핑만 만료 처리할 수 있습니다.");
        if (databaseId == null) {
            throw new IllegalStateException("databaseId가 있는 CREATING 매핑만 조회 재개할 수 있습니다.");
        }
        status = NotionDatabaseMappingStatus.FAILED;
        failureCode = NotionDatabaseFailureCode.UNKNOWN_PROVIDER_ERROR;
        updatedAt = now(clock);
    }

    /** 결과가 불명확한 생성 선점을 자동 재시도 금지 상태로 전환하고 외부 resource 정보는 보존한다. */
    public void requireReconciliation(Clock clock) {
        requireStatus(NotionDatabaseMappingStatus.CREATING, "CREATING 매핑만 조정 필요 상태로 전환할 수 있습니다.");
        status = NotionDatabaseMappingStatus.RECONCILIATION_REQUIRED;
        failureCode = NotionDatabaseFailureCode.CREATE_OUTCOME_UNKNOWN;
        updatedAt = now(clock);
    }

    /** CREATING 선점 시각부터 주어진 lease가 아직 지나지 않았는지 현재 Clock 기준으로 판정한다. */
    public boolean isCreatingLeaseActive(Clock clock, Duration lease) {
        Objects.requireNonNull(clock, "clock은 필수입니다.");
        Duration normalizedLease = Objects.requireNonNull(lease, "lease는 필수입니다.");
        if (normalizedLease.isNegative() || normalizedLease.isZero()) {
            throw new IllegalArgumentException("lease는 양수여야 합니다.");
        }
        return status == NotionDatabaseMappingStatus.CREATING
                && updatedAt.plus(normalizedLease).isAfter(clock.instant());
    }

    /** Database 생성 직후 식별자를 기록해 이후 실패가 조회 단계부터 재개될 수 있게 한다. */
    public void recordDatabaseId(String databaseId, Clock clock) {
        requireStatus(NotionDatabaseMappingStatus.CREATING, "CREATING 매핑에만 databaseId를 기록할 수 있습니다.");
        String normalized = requireText(databaseId, 255, "databaseId");
        // ponytail: 동일 응답의 재기록은 허용하지만 다른 Database로의 교체는 중복 생성을 숨기므로 거부한다.
        if (this.databaseId != null && !this.databaseId.equals(normalized)) {
            throw new IllegalStateException("이미 다른 databaseId가 기록되어 있습니다.");
        }
        this.databaseId = normalized;
        updatedAt = now(clock);
    }

    /** 생성된 Database의 Data Source와 URL을 확정하고 매핑을 ACTIVE로 전환한다. */
    public void activate(String dataSourceId, String url, Clock clock) {
        requireStatus(NotionDatabaseMappingStatus.CREATING, "CREATING 매핑만 활성화할 수 있습니다.");
        if (databaseId == null) {
            throw new IllegalStateException("databaseId 기록 후 활성화할 수 있습니다.");
        }
        this.dataSourceId = requireText(dataSourceId, 255, "dataSourceId");
        this.url = requireText(url, 2048, "url");
        status = NotionDatabaseMappingStatus.ACTIVE;
        failureCode = null;
        updatedAt = now(clock);
    }

    /** 현재 생성 시도를 FAILED로 마감하며, 이미 기록한 databaseId는 재시도를 위해 지우지 않는다. */
    public void fail(NotionDatabaseFailureCode failureCode, Clock clock) {
        requireStatus(NotionDatabaseMappingStatus.CREATING, "CREATING 매핑만 실패 처리할 수 있습니다.");
        this.failureCode = Objects.requireNonNull(failureCode, "failureCode는 필수입니다.");
        status = NotionDatabaseMappingStatus.FAILED;
        updatedAt = now(clock);
    }

    private void requireStatus(NotionDatabaseMappingStatus expected, String message) {
        if (status != expected) {
            throw new IllegalStateException(message);
        }
    }

    private static Long requirePositive(Long value, String field) {
        if (value == null || value <= 0) {
            throw new IllegalArgumentException(field + "는 양수여야 합니다.");
        }
        return value;
    }

    private static String requireText(String value, int maxLength, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + "는 비어 있을 수 없습니다.");
        }
        String normalized = value.trim();
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(field + " 길이는 " + maxLength + "자를 초과할 수 없습니다.");
        }
        return normalized;
    }

    private static Instant now(Clock clock) {
        return Objects.requireNonNull(clock, "clock은 필수입니다.").instant();
    }
}
