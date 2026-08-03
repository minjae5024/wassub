package com.sixmen.backend.integration.notion.database.repository;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Workspace에 속한 목적별 Database 매핑 상태를 영속화한다. */
public interface NotionDatabaseMappingRepository extends JpaRepository<NotionDatabaseMapping, Long> {

    /** Workspace row 잠금 획득 후 parent 및 목적별 현재 상태를 한 번에 판정할 수 있도록 전체 매핑을 조회한다. */
    Optional<NotionDatabaseMapping> findByWorkspaceIdAndPurpose(
            Long workspaceId, NotionDatabasePurpose purpose);

    /** 같은 Workspace와 목적의 후속 쓰기 작업을 직렬화하도록 매핑 row를 잠금 조회한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select mapping from NotionDatabaseMapping mapping
            where mapping.workspaceId = :workspaceId and mapping.purpose = :purpose
            """)
    Optional<NotionDatabaseMapping> findByWorkspaceIdAndPurposeForUpdate(
            @Param("workspaceId") Long workspaceId,
            @Param("purpose") NotionDatabasePurpose purpose);

    List<NotionDatabaseMapping> findAllByWorkspaceIdOrderByPurpose(Long workspaceId);

    /** Workspace 잠금 다음에 목적 순서로 모든 매핑을 잠가 준비 작업과 결과 기록의 stale overwrite를 막는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select mapping from NotionDatabaseMapping mapping
            where mapping.workspaceId = :workspaceId
            order by mapping.purpose
            """)
    List<NotionDatabaseMapping> findAllByWorkspaceIdForUpdateOrderByPurpose(
            @Param("workspaceId") Long workspaceId);

    /** provider Workspace 전환 시 외부 Database 식별자를 Entity 적재 없이 일괄 제거한다. */
    @Modifying(flushAutomatically = true)
    @Query("delete from NotionDatabaseMapping mapping where mapping.workspaceId = :workspaceId")
    int deleteAllByWorkspaceIdInBulk(@Param("workspaceId") Long workspaceId);

    /** 동시 결과 기록이 같은 CREATING snapshot을 수정하지 못하도록 매핑 row를 전이 종료까지 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select mapping from NotionDatabaseMapping mapping where mapping.id = :id")
    Optional<NotionDatabaseMapping> findByIdForUpdate(@Param("id") Long id);
}
