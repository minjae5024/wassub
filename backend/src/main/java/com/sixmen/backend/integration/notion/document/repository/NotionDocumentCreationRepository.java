package com.sixmen.backend.integration.notion.document.repository;

import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreation;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository boundary for idempotency lookup and short transactional state changes. */
public interface NotionDocumentCreationRepository extends JpaRepository<NotionDocumentCreation, Long> {

    Optional<NotionDocumentCreation> findByWorkspaceIdAndIdempotencyKey(
            Long workspaceId, String idempotencyKey);

    // ponytail: uniqueness handles simultaneous inserts, while this lock serializes updates after a row
    // already exists so concurrent callbacks cannot both observe PROCESSING.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select creation from NotionDocumentCreation creation
            where creation.workspaceId = :workspaceId
              and creation.idempotencyKey = :idempotencyKey
            """)
    Optional<NotionDocumentCreation> findByWorkspaceIdAndIdempotencyKeyForUpdate(
            @Param("workspaceId") Long workspaceId,
            @Param("idempotencyKey") String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select creation from NotionDocumentCreation creation where creation.id = :id")
    Optional<NotionDocumentCreation> findByIdForUpdate(@Param("id") Long id);

    /** 워크스페이스 삭제 시 그 팀의 문서 생성 이력을 Entity 적재 없이 일괄 제거한다. */
    @Modifying(flushAutomatically = true)
    @Query("delete from NotionDocumentCreation creation where creation.workspaceId = :workspaceId")
    int deleteAllByWorkspaceIdInBulk(@Param("workspaceId") Long workspaceId);
}
