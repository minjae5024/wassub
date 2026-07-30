package com.sixmen.backend.integration.notion.repository;

import com.sixmen.backend.integration.notion.domain.NotionConnection;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 서비스 사용자별 단일 Notion 연결을 조회하고 저장한다. */
public interface NotionConnectionRepository extends JpaRepository<NotionConnection, Long> {

    /** 재연결 시 새 행 대신 기존 사용자 연결을 갱신하기 위해 조회한다. */
    Optional<NotionConnection> findByServiceWorkspaceId(Long serviceWorkspaceId);

    /** 동일 사용자의 refresh가 여러 인스턴스에서 동시에 실행되지 않도록 연결 행에 쓰기 잠금을 건다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select connection from NotionConnection connection where connection.serviceWorkspaceId = :serviceWorkspaceId")
    Optional<NotionConnection> findByServiceWorkspaceIdForUpdate(@Param("serviceWorkspaceId") Long serviceWorkspaceId);
}
